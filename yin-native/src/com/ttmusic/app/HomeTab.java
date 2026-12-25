package com.ttmusic.app;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class HomeTab extends Tab {
    private final TextView[] statNums = new TextView[3];
    private final LinearLayout hotFlow;
    private final TextView sourceHint;
    private final TextView serverInfo;
    private boolean loading = false;

    private final LinearLayout columns, left, right, stats;
    private final ScrollView trends;
    private final boolean car;
    private long lastTap;
    void stopHero() {if(banner!=null)banner.play(false);}
    private Aura banner;
    void playback(boolean active) {
        PlayerService svc=PlayerService.instance;
        if(banner!=null) {
            banner.palette(svc==null?null:svc.artworkForUi());
            banner.playbackStrength(active);
            boolean visible=root.isShown() && a.homeSurfaceActive();
            banner.play(visible);
        }
    }

    public HomeTab(MainActivity a) {
        super(a);
        car = CarUi.isEnabled(a);
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout box = Ui.col(a);
        int gutter=Ui.pageGutter(a);
        box.setPadding(gutter,Ui.pageTop(a),gutter,Ui.pageBottom(a));
        sv.addView(box);

        columns=Ui.row(a);
        columns.setBaselineAligned(false);
        columns.setGravity(Gravity.TOP);
        box.addView(columns,spaced(0));
        left=Ui.col(a);
        right=Ui.col(a);
        columns.addView(left);
        columns.addView(right);
        left.addView(feature(0,"Yin-Music","随心听",v -> {
            long now=android.os.SystemClock.elapsedRealtime();
            if (lastTap>0 && now-lastTap<2500) return;
            lastTap=now;
            App.toast("正在准备随心听…");
            VoiceSearch.playRandomFallback(a);
        }),Ui.match());
        sourceHint = Ui.tv(a,"还没有可用音源，点此设置",14,Ui.MUTED,true);
        sourceHint.setPadding(dp(14),dp(14),dp(14),dp(14));
        Ui.preparePillRow(sourceHint,0);
        sourceHint.setVisibility(View.GONE);
        sourceHint.setOnClickListener(v -> a.switchTab(4));
        left.addView(sourceHint,spaced(12));
        LinearLayout shortcuts=Ui.row(a);
        shortcuts.setBaselineAligned(false);
        shortcuts.addView(feature(1,"排行榜","热门单曲",v -> a.switchTab(2)),Ui.lp(0,-2,1));
        LinearLayout.LayoutParams second=Ui.lp(0,-2,1);
        second.leftMargin=dp(8);
        shortcuts.addView(feature(2,"歌单广场","分类精选",v -> a.switchTab(3)),second);
        shortcuts.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        left.addView(shortcuts,spaced(16));
        TextView searchHeading=Ui.typed(a,"大家都在搜",Ui.TEXT,OlbyTypography.Role.HEADLINE_SMALL,24);searchHeading.setPadding(0,0,0,dp(8));right.addView(searchHeading);
        hotFlow=Ui.col(a);
        Ui.panel(hotFlow,24,.08f,true);
        hotFlow.setPadding(dp(16),dp(8),dp(16),dp(8));
        textStatus("正在加载热搜…");
        trends=new ScrollView(a);
        trends.setVerticalScrollBarEnabled(false);
        right.addView(trends);
        trends.addView(hotFlow);
        stats=Ui.col(a);
        stats.addView(Ui.sectionTitle(a,"媒体库"));
        LinearLayout counts=Ui.row(a);
        String[] labels={"艺术家","专辑","曲目"};
        for(int i=0;i<3;i++){
            LinearLayout col=Ui.col(a);
            statNums[i]=Ui.tv(a,"—",32,Ui.TEXT,true);
            {Ui.oneLine(statNums[i]);statNums[i].setAutoSizeTextTypeUniformWithConfiguration(24,32,8,android.util.TypedValue.COMPLEX_UNIT_SP);}col.addView(statNums[i]);
            col.addView(Ui.tv(a,labels[i],13,Ui.MUTED,false));
            counts.addView(col,Ui.lp(0,-2,1));
        }
        stats.addView(counts);
        serverInfo=Ui.tv(a,"",12,Ui.MUTED,false);
        serverInfo.setPadding(0,dp(14),0,0);
        stats.addView(serverInfo);
        root=sv;
        arrange();
    }

    void arrange() {
        boolean wide=a.contentWidthDp()>=900;
        if (trends.getParent()!=null) right.removeView(trends);
        if (hotFlow.getParent()!=null) ((ViewGroup)hotFlow.getParent()).removeView(hotFlow);
        if (wide) {
            trends.addView(hotFlow);
            right.addView(trends,Ui.lp(-1,dp(car ? 490 : 440)));
        } else right.addView(hotFlow);
        columns.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        left.setLayoutParams(wide ? Ui.lp(0,-2,1.23f) : Ui.match());
        LinearLayout.LayoutParams rp=wide ? Ui.lp(0,-2,1) : spaced(16);
        if(wide) rp.leftMargin=dp(26);
        right.setLayoutParams(rp);
        if(stats.getParent()!=null) ((ViewGroup)stats.getParent()).removeView(stats);
        // Real library statistics remain available in Mine > account/library, not duplicate recommendation content.
    }

    private int dp(int n) { return Ui.dp(a,n); }

    private android.widget.FrameLayout feature(int kind,String title,String caption,View.OnClickListener click) {
        boolean main=kind==0;
        android.widget.FrameLayout frame=new android.widget.FrameLayout(a);
        if(main){
            // Latest user layout: one compact content row, no repeated brand/greeting/hero copy.
            frame.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            frame.setClipChildren(false);frame.setClipToPadding(false);
            LinearLayout row=Ui.row(a);row.setGravity(Gravity.CENTER_VERTICAL);
            row.setClipChildren(false);row.setClipToPadding(false);
            TextView heading=Ui.tv(a,"随心听",a.contentWidthDp()<340?24:32,Ui.TEXT,true);
            Ui.oneLine(heading);row.addView(heading,Ui.lp(0,-2,1));
            TextView play=Ui.tv(a,"立即播放",16,Ui.TEXT,true);
            play.setGravity(Gravity.CENTER);play.setFocusable(true);
            play.setMinHeight(dp(Ui.target(a)));play.setMinWidth(dp(Ui.target(a)));
            play.setPadding(dp(16),dp(8),dp(16),dp(8));
            Ui.styleNeutralLensAction(play,16);Ui.actionGlyph(play,"play",false);
            play.setOnClickListener(click);
            LinearLayout.LayoutParams actionLp=Ui.lp(-2,-2);actionLp.leftMargin=dp(8);
            row.addView(play,actionLp);
            frame.setMinimumHeight(dp(Ui.target(a)+8));
            frame.addView(row,new android.widget.FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_VERTICAL));
            return frame;
        }
        frame.setBackground(Ui.roundStroke(android.graphics.Color.TRANSPARENT,dp(16),Ui.STROKE,dp(1)));
        frame.setMinimumHeight(dp(Ui.target(a)));
        LinearLayout row=Ui.row(a);row.setPadding(dp(12),0,dp(8),0);row.setGravity(Gravity.CENTER_VERTICAL);
        TextView glyph=Ui.icon(a,kind==1?"chart":"albums",null,Ui.MUTED,20);
        glyph.setBackground(null);glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(glyph,Ui.lp(dp(20),dp(20)));
        TextView heading=Ui.typed(a,title,Ui.TEXT,OlbyTypography.Role.LABEL_LARGE,19);
        heading.setPadding(dp(8),0,0,0);heading.setMaxLines(2);row.addView(heading,Ui.lp(0,-2,1));
        frame.addView(row,new android.widget.FrameLayout.LayoutParams(-1,-1,Gravity.CENTER_VERTICAL));
        frame.setFocusable(true);frame.setContentDescription(title);frame.setOnClickListener(click);Motion.pressRow(frame);
        return frame;
    }

    void showLibraryStats(){
        String[] labels={"艺术家","专辑","曲目"};
        StringBuilder text=new StringBuilder();
        for(int i=0;i<3;i++){if(i>0)text.append('\n');text.append(labels[i]).append("  ").append(statNums[i].getText());}
        new MusicDialog(a).setTitle("媒体库").setMessage(text.toString()).setPositiveButton("关闭",null).show();
    }

    private LinearLayout.LayoutParams spaced(int top) {
        LinearLayout.LayoutParams lp=Ui.match();
        lp.topMargin=dp(top);
        return lp;
    }

    private void textStatus(String message) {
        TextView t=Ui.tv(a,message,14,Ui.MUTED,false);
        t.setPadding(dp(8),dp(16),dp(8),dp(16));
        hotFlow.addView(t);
    }

    @Override
    public void onShow() {
        serverInfo.setText("服务器：" + Prefs.server() + (Prefs.loggedIn() ? "  ·  已登录 " + Prefs.username() : "  ·  未登录"));
        playback(PlayerService.instance!=null && PlayerService.instance.isPlaying);
        if (!loading) refresh();
    }

    private void refresh() {
        loading = true;
        App.bg(() -> {
            String[] stats = new String[]{"-", "-", "-"};
            try {
                JSONObject s = Api.homeStats();
                stats[0] = String.valueOf(s.optInt("artistCount", 0));
                stats[1] = String.valueOf(s.optInt("albumCount", 0));
                stats[2] = String.valueOf(s.optInt("songCount", 0));
            } catch (Throwable ignored) {
            }
            List<String> hot = new ArrayList<>();
            try {
                JSONArray arr = Api.hotSearch("tx");
                for (int i = 0; i < arr.length() && hot.size() < 36; i++) {
                    String w = arr.optString(i, "");
                    if (!w.trim().isEmpty()) hot.add(w.trim());
                }
            } catch (Throwable ignored) {
            }
            boolean hasSource = true;
            try {
                String user = Prefs.loggedIn() ? Prefs.username() : "default";
                JSONArray srcs = Api.sources(user);
                hasSource = false;
                for (int i = 0; i < srcs.length(); i++) {
                    JSONObject o = srcs.optJSONObject(i);
                    if (o != null && o.optBoolean("enabled", false)) {
                        hasSource = true;
                        break;
                    }
                }
            } catch (Throwable ignored) {
            }
            final String[] fStats = stats;
            final List<String> fHot = hot;
            final boolean fHasSource = hasSource;
            App.ui(() -> {
                loading = false;
                if (a.isFinishing() || a.isDestroyed()) return;
                for (int i = 0; i < 3; i++) statNums[i].setText(fStats[i]);
                sourceHint.setVisibility(fHasSource ? View.GONE : View.VISIBLE);
                a.suggest(fHot);
                hotFlow.removeAllViews();
                if (fHot.isEmpty()) {
                    TextView empty = Ui.tv(a, "暂无热搜，下次进入首页时会重试", 14, Ui.MUTED, false);
                    empty.setPadding(Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14));
                    hotFlow.addView(empty);
                } else {
                    for (int i = 0; i < fHot.size(); i++) {
                        final String word = fHot.get(i);
                        LinearLayout item = Ui.row(a);
                        item.setMinimumHeight(dp(car?76:52));
                        item.setPadding(0,Ui.dp(a,8),0,Ui.dp(a,8));
                        Ui.preparePillRow(item,Ui.SURFACE2);
                        item.setFocusable(true);
                        item.setOnClickListener(v -> a.openSearch(word));
                        TextView rank = Ui.tv(a, String.format(java.util.Locale.ROOT, "%02d", i + 1), 13, i < 3 ? Ui.PRIMARY : Ui.MUTED, true);
                        item.addView(rank, Ui.lp(Ui.dp(a, 32), -2));
                        item.addView(Ui.tv(a, word, 16, Ui.TEXT, false), Ui.lp(0, -2, 1));
                        TextView arrow=Ui.icon(a,"go",null,Ui.MUTED,17);
                        arrow.setBackground(null);
                        item.addView(arrow,Ui.lp(dp(20),dp(20)));
                        if(i>0) hotFlow.addView(Ui.separator(a));
                        hotFlow.addView(item,Ui.match());
                    }
                }
            });
        });
    }
}

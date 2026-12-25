package com.ttmusic.app;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class SongAdapter extends BaseAdapter {
    public interface Callback {
        void onPlay(int position, Song song);

        void onAdd(int position, Song song);

        void onLongPress(int position, Song song);
    }

    private final Context ctx;
    private final List<Song> items = new ArrayList<>();
    private Callback cb;
    private boolean showAdd = true;
    private boolean ranked;
    void setRanked(boolean value){ranked=value;notifyDataSetChanged();}
    private int queueIndex=-1;
    void setQueueIndex(int index) {
        if(queueIndex==index) return;
        queueIndex=index;
        notifyDataSetChanged();
    }
    private String playingKey = "";

    public SongAdapter(Context ctx, Callback cb) {
        this.ctx = ctx;
        this.cb = cb;
    }

    public void setCallback(Callback cb) {
        this.cb = cb;
    }

    public void setShowAdd(boolean showAdd) {
        this.showAdd = showAdd;
    }

    public void setItems(List<Song> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    public void append(List<Song> list) {
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    public List<Song> getItems() {
        return items;
    }

    public void setPlayingKey(String key) {
        String k = key == null ? "" : key;
        if (!k.equals(playingKey)) {
            playingKey = k;
            notifyDataSetChanged();
        }
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Object getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    static class Holder {
        LinearLayout root;
        ImageView cover;
        TextView name;
        TextView badge;
        TextView sub;
        TextView add;
        TextView dur;
        TextView rank;
    }

    @Override
    public View getView(final int position, View convertView, ViewGroup parent) {
        Holder h;
        if (convertView == null) {
            h = new Holder();
            boolean car = CarUi.isEnabled(ctx);
            Ui.ListRow item = new Ui.ListRow(ctx,false);
            LinearLayout root = item.content;
            LibraryChrome.songRow(root,false);

            TextView rank=Ui.tv(ctx,"",12,Ui.MUTED,true);rank.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            root.addView(rank,Ui.lp(Ui.dp(ctx,30),-2));
            ImageView cover = new ImageView(ctx);
            cover.setLayoutParams(new LinearLayout.LayoutParams(car?Ui.rowCover(ctx,false):Ui.dp(ctx,44),car?Ui.rowCover(ctx,false):Ui.dp(ctx,44)));
            root.addView(cover);

            LinearLayout mid = new LinearLayout(ctx);
            mid.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            mlp.leftMargin = Ui.dp(ctx, 8);
            mlp.rightMargin = Ui.dp(ctx, 8);
            mid.setLayoutParams(mlp);

            LinearLayout titleRow = new LinearLayout(ctx);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView name = Ui.tv(ctx, "", 16, Ui.TEXT, true);
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            titleRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            titleRow.setBaselineAligned(false);
            titleRow.addView(name, new LinearLayout.LayoutParams(0,-2,1f));

            TextView badge = Ui.tv(ctx, "", 12, Ui.MUTED, true);
            Ui.oneLine(badge);
            badge.setMaxWidth(Ui.dp(ctx,70));
            int badgePadH = Ui.dp(ctx, 5);
            int badgePadV = Ui.dp(ctx, 1);
            badge.setPadding(badgePadH, badgePadV, badgePadH, badgePadV);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.leftMargin = Ui.dp(ctx, 6);
            titleRow.addView(badge, blp);
            // Weighted text is measured once within the remaining real row width.
            // No per-layout width callback or parent-size guess on scroll.

            mid.addView(titleRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView sub = Ui.tv(ctx, "", 14, Ui.MUTED, false);
            sub.setMaxLines(2);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = Ui.dp(ctx,8);
            mid.addView(sub, slp);
            root.addView(mid);

            TextView dur = Ui.tv(ctx, "", 11, Ui.MUTED, false);
            dur.setPadding(0, 0, Ui.dp(ctx, 6), 0);
            root.addView(dur);

            TextView add = LibraryChrome.more(ctx,"歌曲操作");
            add.setGravity(Gravity.CENTER);
            add.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(ctx,Ui.target(ctx)), Ui.dp(ctx,Ui.target(ctx))));
            root.addView(add);

            h.root = root;
            h.rank = rank;
            h.cover = cover;
            h.name = name;
            h.badge = badge;
            h.sub = sub;
            h.add = add;
            h.dur = dur;
            item.setTag(h);
            convertView = item;
        } else {
            h = (Holder) convertView.getTag();
        }

        final Song song = items.get(position);
        boolean playing = queueIndex>=0 ? position==queueIndex : !playingKey.isEmpty() && playingKey.equals(song.key());
        h.rank.setVisibility(ranked?View.VISIBLE:View.GONE);
        if(ranked){h.rank.setText(String.format(java.util.Locale.ROOT,"%02d",position+1));h.rank.setTextColor(position<3?(Ui.TEXT):Ui.MUTED);}
        h.name.setText(song.name);
        h.name.setTextColor(Ui.TEXT);
        Ui.bindListRow(h.root,playing?Ui.TINT:queueIndex>=0?Ui.SURFACE2:Ui.SURFACE,playing);
        h.root.setFocusable(true);
        String tag = queueIndex>=0 ? "" : song.badge();
        if (tag.isEmpty()) {
            h.badge.setVisibility(View.GONE);
        } else {
            h.badge.setVisibility(View.VISIBLE);
            h.badge.setText(tag);
            boolean original = song.badgeOriginal();
            {
                h.badge.setTextColor(Ui.MUTED);
                h.badge.setBackground(null); // Metadata label, not an extra pill or gold action.
            }
        }
        h.sub.setText(queueIndex>=0?song.singer:song.subtitle());
        h.sub.setTextColor(Ui.MUTED);
        h.dur.setTextColor(Ui.MUTED);
        h.dur.setText(queueIndex>=0?String.valueOf(position+1):song.interval);
                int available=parent.getWidth()>0?Math.round(parent.getWidth()/ctx.getResources().getDisplayMetrics().density):ctx.getResources().getConfiguration().screenWidthDp;
        boolean compact=CarUi.isEnabled(ctx)&&available<340;
        Ui.setVisible(h.cover,!compact||available>=280);
        Ui.setVisible(h.dur,queueIndex>=0 || available>=410);
        h.root.setContentDescription(song.name+(song.singer.isEmpty()?"":"，"+song.singer)+(playing?"，正在播放":""));
        ImageLoader.loadSong(h.cover,song,Ui.dp(ctx,96));

        if (showAdd) {
            h.add.setVisibility(View.VISIBLE);
            Ui.setIcon(h.add,"more","歌曲操作："+song.name,Ui.MUTED,21);
            h.add.setOnClickListener(v -> {
                if (cb != null) cb.onAdd(position, song);
            });
        } else {
            h.add.setVisibility(View.GONE);
        }

        h.root.setOnClickListener(v -> {
            if (cb != null) cb.onPlay(position, song);
        });
        h.root.setOnLongClickListener(v -> {
            if (cb != null) cb.onLongPress(position, song);
            return true;
        });
        return convertView;
    }
}




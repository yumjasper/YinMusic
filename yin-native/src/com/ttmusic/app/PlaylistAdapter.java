package com.ttmusic.app;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class PlaylistAdapter extends BaseAdapter {
    public static class Item {
        public String id = "";
        public String name = "";
        public String author = "";
        public String img = "";
        public String desc = "";
        public String playCount = "";
        public String source = "";
        public JSONObject raw;
    }

    public interface OnClick {
        void onClick(Item item);
    }

    private final Context ctx;
    private final List<Item> items = new ArrayList<>();
    private final OnClick onClick;

    public PlaylistAdapter(Context ctx, OnClick onClick) {
        this.ctx = ctx;
        this.onClick = onClick;
    }

    public static List<Item> parseList(JSONArray arr) {
        List<Item> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Item it = new Item();
            it.raw = o;
            it.id = PlaylistResponse.scalarText(o, "id", "songListId", "playlistId");
            it.name = PlaylistResponse.humanText(o, "name", "title");
            it.author = PlaylistResponse.humanText(o, "author", "nickname", "creator");
            if(it.author.isEmpty())it.author=PlaylistResponse.humanText(o.optJSONObject("creator"),"nickname","name","username");
            it.img = ImageLoader.artworkUrl(o); // only actual URL syntax is accepted by ImageLoader
            it.desc = PlaylistResponse.humanText(o, "desc", "description");
            it.playCount = PlaylistResponse.humanText(o, "play_count", "playCount", "playCountText");
            it.source = PlaylistResponse.scalarText(o, "source");
            if(it.id.isEmpty() || it.name.isEmpty()) continue;
            out.add(it);
        }
        return out;
    }

    public void setItems(List<Item> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    public void append(List<Item> list) {
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    public List<Item> getItems() {
        return items;
    }

    public void clear() {
        items.clear();
        notifyDataSetChanged();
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
        TextView meta;
        TextView desc;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Holder h;
        if (convertView == null) {
            h = new Holder();
            Ui.ListRow item=new Ui.ListRow(ctx,true);
            LinearLayout root=item.content;
            LibraryChrome.songRow(root,true);

            ImageView cover = new ImageView(ctx);
            cover.setLayoutParams(new LinearLayout.LayoutParams(Ui.rowCover(ctx,true), Ui.rowCover(ctx,true)));
            root.addView(cover);

            LinearLayout mid = new LinearLayout(ctx);
            mid.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            mlp.leftMargin = Ui.dp(ctx, 8);
            mid.setLayoutParams(mlp);

            TextView name = Ui.tv(ctx, "", 16, Ui.TEXT, true);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(name);

            final TextView meta = Ui.tv(ctx, "", 14, Ui.MUTED, false);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.topMargin = Ui.dp(ctx,8);
            {meta.setMaxLines(2);meta.setEllipsize(TextUtils.TruncateAt.END);}
            mid.addView(meta, plp);

            TextView desc = Ui.tv(ctx, "", 14, Ui.MUTED, false);
            desc.setMaxLines(2);
            desc.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = Ui.dp(ctx,8);
            mid.addView(desc, dlp);

            root.addView(mid);
            TextView arrow=Ui.icon(ctx,"go",null,Ui.MUTED,18);
            arrow.setBackground(null);
            root.addView(arrow,Ui.lp(Ui.dp(ctx,26),Ui.dp(ctx,32)));

            h.root = root;
            h.cover = cover;
            h.name = name;
            h.meta = meta;
            h.desc = desc;
            item.setTag(h);
            convertView = item;
        } else {
            h = (Holder) convertView.getTag();
        }

        final Item it = items.get(position);
        Ui.bindListRow(h.root,Ui.SURFACE,false);
        h.name.setText(it.name);
        StringBuilder meta = new StringBuilder();
        if (!it.author.isEmpty()) meta.append(it.author);
        if (!it.playCount.isEmpty()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append("播放 ").append(it.playCount);
        }
        h.meta.setText(meta.toString());
        h.desc.setText(it.desc.replace("\n", " "));
        h.desc.setVisibility(it.desc.isEmpty() ? View.GONE : View.VISIBLE);
        h.cover.setTag(R.drawable.ic_note,it.name);
        ImageLoader.load(h.cover, it.img, Ui.dp(ctx, 120));

        h.root.setOnClickListener(v -> {
            if (onClick != null) onClick.onClick(it);
        });
        return convertView;
    }
}



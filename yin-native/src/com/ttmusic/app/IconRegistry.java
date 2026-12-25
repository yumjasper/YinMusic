package com.ttmusic.app;
import android.content.Context;
import android.graphics.drawable.Drawable;
/** Official MingCute (Apache-2.0) and selected Google Rounded icons.
 * See res/raw/yin_icons_notice.txt and the preserved upstream SVGs. */
final class IconRegistry {
    private IconRegistry() {}
    static int id(String key) {
        if(key==null)return 0;
        switch(key) {
            case "star": return R.drawable.yin_icon_star;
            case "appearance": return R.drawable.yin_icon_appearance;
            case "palette": return R.drawable.yin_icon_palette;
            case "locate": return R.drawable.yin_icon_locate;
            case "check": return R.drawable.yin_icon_check;
            case "sort": return R.drawable.yin_icon_sort;
            case "disc": return R.drawable.yin_icon_disc;
            case "wave": return R.drawable.yin_icon_wave;
            case "repeat": return R.drawable.yin_icon_repeat;
            case "single": return R.drawable.yin_icon_single;
            case "random": return R.drawable.yin_icon_random;
            case "go": return R.drawable.yin_icon_go;
            case "download": return R.drawable.yin_icon_download;
            case "home": return R.drawable.yin_icon_home;
            case "home-fill": case "home_fill": return R.drawable.yin_icon_home_fill;
            case "search": return R.drawable.yin_icon_search;
            case "search-fill": case "search_fill": return R.drawable.yin_icon_search_fill;
            case "chart": return R.drawable.yin_icon_chart;
            case "chart-fill": case "chart_fill": return R.drawable.yin_icon_chart_fill;
            case "albums": return R.drawable.yin_icon_albums;
            case "albums-fill": case "albums_fill": return R.drawable.yin_icon_albums_fill;
            case "person": return R.drawable.yin_icon_person;
            case "person-fill": case "person_fill": return R.drawable.yin_icon_person_fill;
            case "down": return R.drawable.yin_icon_down;
            case "back": return R.drawable.yin_icon_back;
            case "next": return R.drawable.yin_icon_next;
            case "prev": return R.drawable.yin_icon_prev;
            case "play": return R.drawable.yin_icon_play;
            case "pause": return R.drawable.yin_icon_pause;
            case "more": return R.drawable.yin_icon_more;
            case "lyrics": return R.drawable.yin_icon_lyrics;
            case "note": return R.drawable.yin_icon_note;
            case "heart": return R.drawable.yin_icon_heart;
            case "heart-fill": case "heart_fill": return R.drawable.yin_icon_heart_fill;
            case "queue": return R.drawable.yin_icon_queue;
            case "comment": return R.drawable.yin_icon_comment;
            case "folder": return R.drawable.yin_icon_folder;
            case "settings": return R.drawable.yin_icon_settings;
            case "cloud": return R.drawable.yin_icon_cloud;
            case "add": return R.drawable.yin_icon_add;
            case "close": return R.drawable.yin_icon_close;
            case "order": return R.drawable.yin_icon_order;
            case "infinity": return R.drawable.yin_icon_infinity;
            case "phone": return R.drawable.yin_icon_phone;
            case "headphones": return R.drawable.yin_icon_headphones;
            case "list": return R.drawable.yin_icon_repeat;
            case "charts": return R.drawable.yin_icon_chart;
            case "playlists": return R.drawable.yin_icon_albums;
            case "mine": return R.drawable.yin_icon_person;
            case "shuffle": return R.drawable.yin_icon_random;
            case "repeat-one": return R.drawable.yin_icon_single;
            case "sequence": return R.drawable.yin_icon_order;
            case "previous": return R.drawable.yin_icon_prev;
            case "transition": return R.drawable.yin_icon_infinity;
            case "local": return R.drawable.yin_icon_phone;
            case "listening": return R.drawable.yin_icon_headphones;
            case "favorite": return R.drawable.yin_icon_heart;
            case "favorite-fill": return R.drawable.yin_icon_heart_fill;
            default: return 0;
        }
    }
    static Drawable drawable(Context context,String key) {
        int resource=id(key);
        return (resource==0 || context==null)?null:context.getDrawable(resource).mutate();
    }
}
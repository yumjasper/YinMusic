package com.ttmusic.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public final class ImageLoader {
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(20 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };
    private static final ArtworkRequestGate<ImageView> GATE=new ArtworkRequestGate<>();

    static String artworkUrl(org.json.JSONObject object) {
        if(object==null)return "";
        String id=object.optString("id","");
        boolean imported=(LocalImport.isImportedId(id)||GrantedAudio.isId(id))&&"download".equals(object.optString("source",""));
        return artworkUrl(object,imported?id:null,imported);
    }
    private static String artworkUrl(org.json.JSONObject object,String identity,boolean localOnly) {
        for(String field:new String[]{"img","picUrl","pic","cover","coverUrl","coverImgUrl","imgUrl","image"}){
            String value=object.optString(field,"").trim();
            if(value.isEmpty()||value.equals("null"))continue;
            if(localOnly){
                if(LocalImport.coverMatches(value,identity)||GrantedAudio.coverMatches(value,identity))return value;
                continue; // Offline records cannot cause remote image lookup.
            }
            if(value.startsWith(LocalImport.COVER_PREFIX)||value.startsWith("yin-granted-cover:"))continue;
            if(value.startsWith("//"))return "https:"+value;
            if(value.startsWith("/"))return Prefs.server()+value;
            if(value.startsWith("https://")||value.startsWith("http://"))return value;
        }
        org.json.JSONObject meta=object.optJSONObject("meta");
        return meta==null?"":artworkUrl(meta,identity,localOnly);
    }

    private ImageLoader() {
    }

    public static void load(final ImageView iv,final String url,final int sizePx){
        load(iv,url,sizePx,null);
    }
    static void load(final ImageView iv,final String url,final int sizePx,Consumer<Bitmap> ready){
        loadArtwork(iv,url,sizePx,null,null,ready);
    }
    static void loadSong(final ImageView iv,Song song,int sizePx){
        loadSongArtwork(iv,song,sizePx,null,null);
    }
    /** A SAF image can only be resolved from the actual authenticated Song.
     * Keep the same request gate, player generation guard and wash callback. */
    static void loadSongArtwork(final ImageView iv,Song song,int sizePx,
                                BooleanSupplier stillValid,Consumer<Bitmap> ready){
        if(GrantedAudio.isSong(song)&&iv!=null){
            final Object token=GATE.begin(iv);
            if(!GATE.current(iv,token,stillValid))return;
            placeholder(iv);
            if(ready!=null)ready.accept(null);
            App.bg(()->{
                Bitmap art=GrantedAudio.bitmap(iv.getContext().getApplicationContext(),song,sizePx);
                App.ui(()->{
                    if(!GATE.current(iv,token,stillValid)){
                        if(art!=null&&!art.isRecycled())art.recycle();return;
                    }
                    if(art!=null)apply(iv,art);
                    if(ready!=null)ready.accept(art);
                });
            });
            return;
        }
        loadArtwork(iv,song==null?"":song.img,sizePx,song==null?null:song.key(),stillValid,ready);
    }
    /** Player passes current song identity and a guard which is evaluated before any visible or cached mutation. */
    static void loadArtwork(final ImageView iv,final String url,final int sizePx,String songIdentity,
                            BooleanSupplier stillValid,Consumer<Bitmap> ready){
        if(iv==null)return;
        final Object token=GATE.begin(iv);
        String u=url==null?"":url.trim();
        if(u.startsWith(LocalImport.COVER_PREFIX)&&!LocalImport.coverMatches(u,songIdentity))u="";
        if(LocalImport.isImportedId(songIdentity)&&!LocalImport.coverMatches(u,songIdentity))u="";
        if(GrantedAudio.isId(songIdentity))u="";
        final String requestUrl=u;
        final String key=u+"#"+sizePx+(songIdentity==null?"":"#song:"+songIdentity);
        if(!GATE.current(iv,token,stillValid))return;
        if(u.isEmpty()){
            placeholder(iv);if(ready!=null)ready.accept(null);return;
        }
        Bitmap cached=CACHE.get(key);
        if(cached!=null&&!cached.isRecycled()){
            if(!GATE.current(iv,token,stillValid))return;
            apply(iv,cached);if(ready!=null)ready.accept(cached);return;
        }
        boolean keepRecord=iv instanceof Turntable&&iv.getDrawable()!=null;
        if(!keepRecord)placeholder(iv);
        final int req=Math.max(sizePx,96);
        App.bg(()->{
            Bitmap bmp=fetchRequest(iv.getContext().getApplicationContext(),requestUrl,songIdentity,req);
            // A rejected result can neither touch the current image/placeholder nor enter the cache.
            App.ui(()->{
                if(!GATE.current(iv,token,stillValid))return;
                if(bmp==null){if(keepRecord||ready!=null)placeholder(iv);if(ready!=null)ready.accept(null);return;}
                CACHE.put(key,bmp);apply(iv,bmp);if(ready!=null)ready.accept(bmp);
            });
        });
    }

    private static Bitmap sleeve;
    private static int style=-1;
    static Bitmap defaultCover(android.content.Context c) {
        if (sleeve==null || style!=Aura.choice()) {
            style=Aura.choice();
            sleeve=Bitmap.createBitmap(640,640,Bitmap.Config.ARGB_8888);
            RecordArt art=new RecordArt(c,3);
            art.layout(0,0,640,640);
            art.draw(new android.graphics.Canvas(sleeve));
        }
        return sleeve;
    }

    private static void placeholder(ImageView iv) {
        if (Boolean.TRUE.equals(iv.getTag(R.drawable.ic_note))) {
            iv.setTag(R.drawable.ic_note,Boolean.TRUE);
            iv.setPadding(0,0,0,0);
            iv.clearColorFilter();
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(defaultCover(iv.getContext()));
            shape(iv);
            return;
        }
        if(iv.getTag(R.drawable.ic_note) instanceof String) {
            iv.clearColorFilter();
            iv.setPadding(0,0,0,0);
            iv.setScaleType(ImageView.ScaleType.FIT_XY);
            iv.setImageDrawable(new PlaylistArt((String)iv.getTag(R.drawable.ic_note)));
            shape(iv);
            return;
        }
        int pad = Ui.dp(iv.getContext(), 10);
        iv.setPadding(pad, pad, pad, pad);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setImageResource(R.drawable.ic_note);
        iv.setColorFilter(Ui.MUTED);
        shape(iv);
    }

    private static void apply(ImageView iv, Bitmap bmp) {
        iv.clearColorFilter();
        iv.setPadding(0, 0, 0, 0);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        shape(iv);
        iv.setImageBitmap(bmp);
    }

    private static void shape(ImageView iv) {
        if (iv instanceof Turntable) return;
        int radius = iv.getLayoutParams() != null && (iv.getLayoutParams().width == 1 || iv.getLayoutParams().width >= Ui.dp(iv.getContext(), 110)) ? 20 : 10;
        iv.setBackground(Ui.round(Ui.TINT, Ui.dp(iv.getContext(), SystemSkin.coverRadius(radius))));
        iv.setClipToOutline(true);
    }

    static void sessionArt(Song song,java.util.function.Consumer<Bitmap> ready){
        if(GrantedAudio.isSong(song)){
            App.bg(()->{
                Bitmap raw=GrantedAudio.bitmap(App.ctx(),song,240);
                if(raw==null){App.ui(()->ready.accept(null));return;}
                int side=Math.min(raw.getWidth(),raw.getHeight());
                Bitmap crop=Bitmap.createBitmap(raw,(raw.getWidth()-side)/2,(raw.getHeight()-side)/2,side,side);
                Bitmap art=Bitmap.createScaledBitmap(crop,240,240,true);
                if(crop!=raw&&crop!=art)crop.recycle();
                if(raw!=art)raw.recycle();
                App.ui(()->ready.accept(art));
            });return;
        }
        sessionArt(song==null?"":song.img,song==null?null:song.key(),ready);
    }
    // Legacy raw URL signature intentionally cannot resolve private image URIs.
    static void sessionArt(String url,java.util.function.Consumer<Bitmap> ready){
        sessionArt(url,null,ready);
    }
    private static void sessionArt(String url,String identity,java.util.function.Consumer<Bitmap> ready){
        if(url==null||url.isEmpty()||(!url.startsWith("https://")&&!url.startsWith("http://")&&!LocalImport.coverMatches(url,identity))){
            App.ui(()->ready.accept(null));return;
        }
        App.bg(()->{
            Bitmap raw=fetchRequest(App.ctx(),url,identity,192);
            if(raw==null){App.ui(()->ready.accept(null));return;}
            int side=Math.min(raw.getWidth(),raw.getHeight());
            Bitmap crop=Bitmap.createBitmap(raw,(raw.getWidth()-side)/2,(raw.getHeight()-side)/2,side,side);
            Bitmap art=Bitmap.createScaledBitmap(crop,240,240,true);
            App.ui(()->ready.accept(art));
        });
    }

    private static Bitmap fetchRequest(android.content.Context context,String url,String identity,int reqSize){
        if(url==null||url.isEmpty())return null;
        if(url.startsWith(LocalImport.COVER_PREFIX)){
            // Private app-owned path only, never URL.openConnection or remote fallback.
            try{
                java.io.File file=LocalImport.coverFile(context,url,identity);
                BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
                BitmapFactory.decodeFile(file.getAbsolutePath(),bounds);
                if(bounds.outWidth<=0||bounds.outHeight<=0||bounds.outWidth>768||bounds.outHeight>768)return null;
                int sample=1;
                while(Math.max(bounds.outWidth,bounds.outHeight)/sample>Math.max(96,reqSize)*2)sample*=2;
                BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=sample;opts.inPreferredConfig=Bitmap.Config.ARGB_8888;
                return BitmapFactory.decodeFile(file.getAbsolutePath(),opts);
            }catch(Exception|OutOfMemoryError rejected){return null;}
        }
        if(LocalImport.isImportedId(identity))return null;
        if(!url.startsWith("https://")&&!url.startsWith("http://"))return null;
        return fetch(url,reqSize);
    }

    private static Bitmap fetch(String url, int reqSize) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(12000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "TTMusicAndroid/1.0");
            if (url.contains("gtimg.cn") || url.contains("qq.com")) {
                conn.setRequestProperty("Referer", "https://y.qq.com/");
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return null;
            InputStream in = conn.getInputStream();
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, opts);
            in.close();
            int w = opts.outWidth;
            int h = opts.outHeight;
            if (w <= 0 || h <= 0) return null;
            int sample = 1;
            while (Math.max(w, h) / sample > reqSize * 2) sample *= 2;
            conn.disconnect();
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(12000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "TTMusicAndroid/1.0");
            if (url.contains("gtimg.cn") || url.contains("qq.com")) {
                conn.setRequestProperty("Referer", "https://y.qq.com/");
            }
            if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return null;
            InputStream in2 = conn.getInputStream();
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            o2.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bmp = BitmapFactory.decodeStream(in2, null, o2);
            in2.close();
            return bmp;
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}

package com.ttmusic.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.os.SystemClock;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.animation.PathInterpolator;
import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.WeakHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * One native night scene, sampled in actual window coordinates by every
 * glass surface. The optical texture is a real CPU-blurred, saturated copy
 * of that scene, NOT a screenshot of arbitrary content behind a View.
 * No RenderEffect/backdrop claims, pixel readback, dependencies or assets.
 */
final class GlassVisuals {
    static final int NIGHT_DEEP = 0xff060a13;
    static final int NIGHT = 0xff0b1322;
    static final int NIGHT_STEEL = 0xff16233a;
    static final int MOON_STEEL = 0xff33517a;
    static final int MOONLIGHT = 0xff7c9cc4;
    static final int CHAMPAGNE = 0xffe4b863;
    private static final AtomicBoolean LOG_SHADER_DRAW=new AtomicBoolean(),LOG_SHADER_FALLBACK=new AtomicBoolean(),
            LOG_SHADOW_DRAW=new AtomicBoolean(),LOG_SIDE_DRAW=new AtomicBoolean(),LOG_SIDE_FALLBACK=new AtomicBoolean(),LOG_EDGE_DRAW=new AtomicBoolean(),LOG_EDGE_FALLBACK=new AtomicBoolean();
    private static void shaderFallback(String reason){
        if(LOG_SHADER_FALLBACK.compareAndSet(false,true))
            android.util.Log.i("YinGlass","material fallback requested API="+Build.VERSION.SDK_INT+" reason="+reason);
    }
    private static final int MAX_TEXTURE_EDGE = 256;
    private static final int MAX_CACHED_WINDOWS = 3;
    private static final int FRAME_COUNT=8,LOW_RAM_FRAME_COUNT=6;
    private static final int PLAYER_FRAME_COUNT=16,PLAYER_LOW_RAM_FRAME_COUNT=8;
    private static final long TICK_MS=100L,LOOP_MS=18000L,PLAYER_LOOP_MS=72000L;
    private static final ExecutorService FRAME_WORKER=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"YinMusic-optics");t.setDaemon(true);return t;
    });
    private static Bitmap grainBitmap;
    private static boolean grainUnavailable;
    // One UI-thread app clock, frozen while no foreground Glass window ticks.
    private static float appPhase;
    private static long appLastTick;
    private static WeakReference<View> clockRoot=new WeakReference<>(null);
    private static final int GRAIN_EDGE=128;
    private static final float BLUR_DP = 48f;
    private static final float SATURATION = 1.8f;
    // UI-thread confined; a weak root key cannot keep Activity alive.
    private static final WeakHashMap<View,Texture> CACHE = new WeakHashMap<>();
    private static final WeakHashMap<View,GlassOptics.Palette> PLAYER_PALETTES=new WeakHashMap<>();
    private static final WeakHashMap<View,GlassOptics.AlbumField> PLAYER_FIELDS=new WeakHashMap<>();
    private static final WeakHashMap<View,Boolean> PLAYER_LYRIC_READING=new WeakHashMap<>();
    private static final WeakHashMap<View,Boolean> PLAYER_WINDOWS=new WeakHashMap<>();
    /** An in-Activity sheet owns its own scene, not the underlying decor. */
    private static final class ScopedPlayer { float phase;boolean active=true;ScopedPlayer(float phase){this.phase=phase;} }
    private static final WeakHashMap<View,ScopedPlayer> SCOPED_PLAYERS=new WeakHashMap<>();
    private static View scopedAncestor(View view){
        for(View cur=view;cur!=null;){
            if(SCOPED_PLAYERS.containsKey(cur))return cur;
            ViewParent p=cur.getParent();cur=p instanceof View?(View)p:null;
        }
        return null;
    }
    private static float phaseFor(View root){
        ScopedPlayer scope=SCOPED_PLAYERS.get(root);return scope!=null?scope.phase:appPhase;
    }
    private static final WeakHashMap<View,SceneMonitor> MONITORS=new WeakHashMap<>();
    /**
     * One observer per actual source window. Hardware display lists may be
     * translated without re-recording child Drawables; invalidate only visible
     * glass containers whose sample positions changed. Native transparent list
     * rows never register. Texture cache remains independent of scroll.
     */
    private static final class SceneMonitor implements ViewTreeObserver.OnScrollChangedListener,
            ViewTreeObserver.OnGlobalLayoutListener,ViewTreeObserver.OnWindowFocusChangeListener,
            View.OnAttachStateChangeListener {
        final WeakReference<View> root;
        final WeakHashMap<View,int[]> panels=new WeakHashMap<>();
        WeakReference<ViewTreeObserver> observed = new WeakReference<>(null);
        final int[] position=new int[2],rootPos=new int[2];
        final Rect visible=new Rect();
        boolean ticking;
        long lastTick;
        final Runnable tick=new Runnable(){
            @Override public void run(){
                View r=root.get();
                if(r==null || !motionAllowed(r)){
                    ticking=false;
                    lastTick=0L;
                    if(clockRoot.get()==r)appLastTick=0L;
                    Texture t=r==null?null:CACHE.get(r);
                    if(t!=null)t.buildAllowed=false;
                    return;
                }
                Texture t=CACHE.get(r);
                long now=SystemClock.uptimeMillis();
                if(t!=null){
                    startPreparation(t,r);
                    boolean changing=t.transitionFrom!=null&&t.transition<1f;
                    if(changing){
                        long elapsed=lastTick==0L?0L:Math.min(250L,Math.max(0L,now-lastTick));
                        t.transition=Math.min(1f,t.transition+elapsed/500f);
                        if(t.transition>=1f)t.transitionFrom=null;
                    }
                    if(t.complete()){
                        ScopedPlayer scope=SCOPED_PLAYERS.get(r);
                        if(scope!=null){
                            long elapsed=lastTick==0L?0L:Math.min(250L,Math.max(0L,now-lastTick));
                            scope.phase=(scope.phase+elapsed/(float)(t.album!=null?PLAYER_LOOP_MS:LOOP_MS))%1f;
                            t.phase=scope.phase;
                        }else{
                            if(clockRoot.get()!=r){
                                clockRoot=new WeakReference<>(r);appLastTick=now;
                            }else{
                                long elapsed=appLastTick==0L?0L:Math.min(250L,Math.max(0L,now-appLastTick));
                                appPhase=(appPhase+elapsed/(float)(t.album!=null?PLAYER_LOOP_MS:LOOP_MS))%1f;appLastTick=now;
                            }
                            t.phase=appPhase;
                        }
                        invalidateVisible();
                    }else if(changing)invalidateVisible();
                }
                lastTick=now;
                r.postDelayed(this,TICK_MS);
            }
        };
        SceneMonitor(View root){this.root=new WeakReference<>(root);root.addOnAttachStateChangeListener(this);attach();}
        void attach(){
            View r=root.get();if(r==null)return;
            ViewTreeObserver observer=r.getViewTreeObserver();
            if(observed.get()==observer || !observer.isAlive())return;
            detachObserver();
            observer.addOnScrollChangedListener(this);
            observer.addOnGlobalLayoutListener(this);
            observer.addOnWindowFocusChangeListener(this);
            observed=new WeakReference<>(observer);
        }
        void detachObserver(){
            ViewTreeObserver o=observed.get();
            if(o!=null&&o.isAlive()){
                o.removeOnScrollChangedListener(this);o.removeOnGlobalLayoutListener(this);
                o.removeOnWindowFocusChangeListener(this);
            }
            observed.clear();
        }
        void sample(View panel,int x,int y,int w,int h,int rw,int rh){
            attach();
            int[] stamp=panels.get(panel);
            if(stamp==null){stamp=new int[6];panels.put(panel,stamp);}
            stamp[0]=x;stamp[1]=y;stamp[2]=w;stamp[3]=h;stamp[4]=rw;stamp[5]=rh;
            updateTicker();
        }
        boolean motionAllowed(View r){
            Texture tex=CACHE.get(r);
            ScopedPlayer scope=SCOPED_PLAYERS.get(r);
            if(scope!=null&&(!scope.active||r.getAlpha()<=.01f||!r.getGlobalVisibleRect(visible)))return false;
            if((tex!=null&&tex.frozenFallback) || !SystemSkin.glass() || !ValueAnimator.areAnimatorsEnabled()
                    || "off".equals(Prefs.get("motion","on"))
                    || !r.isAttachedToWindow() || !r.isShown()
                    || r.getWindowVisibility()!=View.VISIBLE) return false;
            if(r.hasWindowFocus())return true;
            // A dialog can own focus while its activity background is visible.
            for(View v:panels.keySet())if(v!=null&&v.isShown()&&v.hasWindowFocus())return true;
            return false;
        }
        void updateTicker(){
            View r=root.get();if(r==null)return;
            Texture t=CACHE.get(r);
            if(!motionAllowed(r)){
                if(t!=null){t.buildAllowed=false;t.transition=1f;t.transitionFrom=null;}
                if(ticking){r.removeCallbacks(tick);ticking=false;lastTick=0L;}
                if(clockRoot.get()==r)appLastTick=0L;
            } else if(!ticking){
                ticking=true;lastTick=0L;r.post(tick);
            }
        }
        void invalidateVisible(){
            for(View v:panels.keySet()){
                if(v!=null&&v.isAttachedToWindow()&&v.isShown()&&v.getGlobalVisibleRect(visible))v.invalidate();
            }
        }
        void invalidateMoved(){
            View r=root.get();if(r==null||!r.isAttachedToWindow())return;
            r.getLocationOnScreen(rootPos);
            int rw=r.getWidth(),rh=r.getHeight();
            for(java.util.Map.Entry<View,int[]> e:panels.entrySet()){
                View v=e.getKey();if(v==null||!v.isAttachedToWindow()||!v.isShown()||!v.getGlobalVisibleRect(visible))continue;
                int[] stamp=e.getValue();v.getLocationOnScreen(position);
                int x=position[0]-rootPos[0],y=position[1]-rootPos[1],w=v.getWidth(),h=v.getHeight();
                if(x!=stamp[0]||y!=stamp[1]||w!=stamp[2]||h!=stamp[3]||rw!=stamp[4]||rh!=stamp[5]){
                    // Re-record only this moved panel's display list. No bitmap
                    // blur occurs unless the source window's size changed.
                    stamp[0]=x;stamp[1]=y;stamp[2]=w;stamp[3]=h;stamp[4]=rw;stamp[5]=rh;
                    v.invalidate();
                }
            }
        }
        @Override public void onScrollChanged(){invalidateMoved();}
        @Override public void onGlobalLayout(){invalidateMoved();updateTicker();}
        @Override public void onWindowFocusChanged(boolean focus){updateTicker();}
        @Override public void onViewAttachedToWindow(View v){attach();updateTicker();}
        @Override public void onViewDetachedFromWindow(View v){
            detachObserver();v.removeCallbacks(tick);ticking=false;lastTick=0L;if(clockRoot.get()==v)appLastTick=0L;
            Texture t=CACHE.get(v);if(t!=null)t.buildAllowed=false;
        }
    }
    private static void monitor(View root,View v,int x,int y){
        if(root==null||v==null||!v.isAttachedToWindow())return;
        SceneMonitor m=MONITORS.get(root);
        if(m==null){m=new SceneMonitor(root);MONITORS.put(root,m);}
        m.sample(v,x,y,v.getWidth(),v.getHeight(),root.getWidth(),root.getHeight());
    }
    private GlassVisuals() {}

    static void scene(View root) {
        if (root != null) root.setBackground(sceneDrawable(root));
    }
    static void installBackground(View root) { scene(root); }
    static void playerScene(View root) {
        if(root==null)return;
        View key=playerKey(root);if(key!=null)PLAYER_WINDOWS.put(key,true);
        scene(root);
    }
    /** Register a genuine child sheet before requesting any album texture.
     * Both descendants and its background resolve to this exact root key. */
    static void scopedPlayerScene(View sheetRoot){
        if(sheetRoot==null)return;
        if(!SCOPED_PLAYERS.containsKey(sheetRoot))SCOPED_PLAYERS.put(sheetRoot,new ScopedPlayer(appPhase));
        PLAYER_WINDOWS.put(sheetRoot,true);
        if(!(sheetRoot.getBackground() instanceof OpticalDrawable))scene(sheetRoot);
    }
    static void setScopedPlayerVisible(View sheetRoot,boolean visible){
        if(sheetRoot==null)return;
        ScopedPlayer scope=SCOPED_PLAYERS.get(sheetRoot);if(scope==null)return;
        scope.active=visible;
        Texture t=CACHE.get(sheetRoot);if(t!=null&&!visible)t.buildAllowed=false;
        SceneMonitor monitor=MONITORS.get(sheetRoot);
        if(monitor!=null){monitor.updateTicker();if(visible)monitor.invalidateVisible();}
        if(visible)sheetRoot.invalidate();
    }
    static int playerAccent(View view){
        return GlassOptics.accent(PLAYER_PALETTES.get(playerKey(view)),SystemSkin.glassLight());
    }
    static void setPlayerArtwork(View view,Bitmap artwork) {
        if(view==null)return;
        View key=playerKey(view);if(key==null)return;
        PLAYER_WINDOWS.put(key,true);
        GlassOptics.AlbumField album=null;
        if(artwork!=null&&!artwork.isRecycled()){
            Bitmap scaled=null,copy=null;
            try{
                scaled=Bitmap.createScaledBitmap(artwork,32,32,true);
                Bitmap read=scaled;
                if(Build.VERSION.SDK_INT>=26 && scaled.getConfig()==Bitmap.Config.HARDWARE){
                    copy=scaled.copy(Bitmap.Config.ARGB_8888,false);read=copy;
                }
                if(read!=null){
                    int[] pixels=new int[read.getWidth()*read.getHeight()];
                    read.getPixels(pixels,0,read.getWidth(),0,0,read.getWidth(),read.getHeight());
                    album=GlassOptics.prepareAlbum(pixels,read.getWidth(),read.getHeight());
                }
            }catch(RuntimeException|OutOfMemoryError ignored){}
            finally{
                if(copy!=null&&copy!=artwork)copy.recycle();
                if(scaled!=null&&scaled!=artwork&&scaled!=copy)scaled.recycle();
            }
        }
        GlassOptics.AlbumField old=PLAYER_FIELDS.get(key);
        if(java.util.Objects.equals(old,album))return;
        if(album==null){
            PLAYER_FIELDS.remove(key);PLAYER_PALETTES.remove(key);
        }else{
            PLAYER_FIELDS.put(key,album);PLAYER_PALETTES.put(key,album.palette);
        }
        invalidatePlayerField(view,key);
    }
    static void setPlayerLyricsVisible(View view,boolean visible){
        // Layout-only transition. Never rebuild, dim, desaturate, or re-phase the
        // album field solely because lyrics enter/leave. Only a new cover updates it.
        if(view!=null)view.invalidate();
    }
    private static void invalidatePlayerField(View view,View key){
        Texture old=CACHE.get(key);if(old!=null)old.buildAllowed=false;
        SceneMonitor monitor=MONITORS.get(key);
        if(monitor!=null){monitor.invalidateVisible();monitor.updateTicker();}
        view.invalidate();key.invalidate();
    }
    private static View playerKey(View v) {
        if(v==null)return null;
        View scope=scopedAncestor(v);if(scope!=null)return scope;
        Context c=v.getContext();
        for(int i=0;c!=null&&i<16;i++){
            if(c instanceof Activity)return ((Activity)c).getWindow().getDecorView();
            if(!(c instanceof ContextWrapper))break;
            Context next=((ContextWrapper)c).getBaseContext();if(next==c)break;c=next;
        }
        return v.getRootView();
    }
    static Drawable sceneDrawable(View root) { return new OpticalDrawable(root,false,0f,0f,false,false,false); }
    static Drawable backgroundDrawable(View root) { return sceneDrawable(root); }

    static void panel(View v,int radiusDp,float whiteFill,boolean elevated) {
        if (v == null) return;
        v.setBackground(panelDrawable(v,radiusDp,whiteFill,elevated));
        opticalOutline(v);
    }
    static void panel(View v,int radiusDp,float whiteFill) { panel(v,radiusDp,whiteFill,true); }
    static Drawable panelDrawable(View v,int radiusDp,float whiteFill,boolean elevated) {
        return new OpticalDrawable(v,true,dp(v,radiusDp),normalFill(whiteFill),elevated,false,false);
    }

    /** Playback control lens: shared bitmap, local mild magnification and
     * displaced highlights. This approximates optics without sampling
     * arbitrary system/foreground content or re-running a button blur. */
    static void lens(View v,int radiusDp,float whiteFill) {
        if(v==null)return;
        v.setBackground(lensDrawable(v,radiusDp,whiteFill));
        opticalOutline(v);
    }
    static Drawable lensDrawable(View v,int radiusDp,float whiteFill) {
        return new OpticalDrawable(v,true,dp(v,radiusDp),Math.min(.10f,normalFill(whiteFill)),true,false,true);
    }

    /** One floating control shell, not the content/list material. */
    static void floating(View v,int radiusDp,float whiteFill) {
        if(v==null)return;
        v.setBackground(floatingDrawable(v,radiusDp,whiteFill));
        opticalOutline(v);
    }
    static Drawable floatingDrawable(View v,int radiusDp,float whiteFill) {
        OpticalDrawable d=new OpticalDrawable(v,true,dp(v,radiusDp),
                normalFill(whiteFill),true,false,false);
        d.floating=true;
        return d;
    }

    /** HyperOS-style auxiliary control material, not iOS lens glass.
     * View dimensions remain the caller's real 46dp minimum touch target. */
    static void sideGlass(View v,int radiusDp){
        if(v==null)return;
        v.setBackground(sideGlassDrawable(v,radiusDp));opticalOutline(v);
    }
    static void sideGlass(View v,int radiusDp,java.util.function.Consumer<Integer> ink){
        sideGlass(v,radiusDp);setSideInkListener(v,ink);
    }
    static void setSideInkListener(View v,java.util.function.Consumer<Integer> ink){
        if(v!=null&&v.getBackground() instanceof OpticalDrawable){
            OpticalDrawable d=(OpticalDrawable)v.getBackground();
            if(d.side){d.sideInkListener=ink;v.invalidate();}
        }
    }
    // UI-thread-only position scratch. No layout mutation and no texture
    // allocation in a glyph draw callback.
    private static final int[] INK_POS=new int[2],INK_ROOT=new int[2];
    static int sideInk(View v){return materialInk(v,true,activeWash(v,true,-.28f));}
    static int neutralInk(View v){return materialInk(v,false,activeWash(v,false,.08f));}
    static int playerTransportInk(View v){
        boolean light=SystemSkin.glassLight();
        View root=v==null?null:sceneRoot(v);Texture t=root==null?null:CACHE.get(root);
        if(t==null||t.initial==null||t.initial.scene==null)return light?Color.BLACK:Color.WHITE;
        boolean complete=t.complete();
        if(t.transportInkReady&&t.transportPhase==t.phase&&t.transportTransition==t.transition
                &&t.transportComplete==complete)return t.transportInk;
        // Shared normalized transport band across normal and lyrics layouts.
        // Sample the same phase and true 24dp filtered field; no page or button-local
        // independent text color decision. Press adds darkness, so ordinary wash
        // is the worst white-ink contrast. Check extra darkness for black.
        double lo=1,hi=0;
        for(int i=0;i<11;i++)for(int j=0;j<5;j++){
            int c=opticalColorAt(t,t.width*(.085f+.083f*i),t.height*(.70f+.063f*j),2,light);
            lo=Math.min(lo,GlassOptics.luminance(GlassOptics.sideTint(c,1f)));
            hi=Math.max(hi,GlassOptics.luminance(GlassOptics.sideTint(c,0f)));
        }
        t.transportInk=GlassOptics.transportInk(lo,hi);t.transportInkReady=true;
        t.transportPhase=t.phase;t.transportTransition=t.transition;t.transportComplete=complete;
        return t.transportInk;
    }
    private static float activeWash(View v,boolean side,float fallback){
        for(View cur=v;cur!=null;){
            if(cur.getBackground() instanceof OpticalDrawable){
                OpticalDrawable d=(OpticalDrawable)cur.getBackground();
                if(d.panel&&d.side==side&&!d.input)
                    return side?-(.28f+.045f*d.interaction):d.baseFill+(.14f-d.baseFill)*d.interaction;
            }
            ViewParent parent=cur.getParent();cur=parent instanceof View?(View)parent:null;
        }
        return fallback;
    }
    /** Positive overlay indicates neutral white wash, negative black tint. */
    static int materialInk(View v,boolean side,float overlay){
        boolean light=SystemSkin.glassLight();
        if(v==null)return light?Color.BLACK:Color.WHITE;
        View root=sceneRoot(v);Texture tex=root==null?null:CACHE.get(root);
        if(tex==null||tex.initial==null||tex.initial.scene==null)return light?Color.BLACK:Color.WHITE;
        v.getLocationOnScreen(INK_POS);root.getLocationOnScreen(INK_ROOT);
        float cx=INK_POS[0]-INK_ROOT[0]+v.getWidth()*.5f,cy=INK_POS[1]-INK_ROOT[1]+v.getHeight()*.5f;
        float span=Math.min(dp(v,12),Math.min(v.getWidth(),v.getHeight())*.24f);
        double lo=1,hi=0;
        for(int i=0;i<5;i++){
            float x=cx+(i==1?-span:i==2?span:0f),y=cy+(i==3?-span:i==4?span:0f);
            int c=opticalColorAt(tex,x,y,side?2:1,light);
            c=blendInkColor(c,overlay<0?Color.BLACK:Color.WHITE,Math.min(1f,Math.abs(overlay)));
            double value=GlassOptics.luminance(c);
            lo=Math.min(lo,value);hi=Math.max(hi,value);
        }
        // Black/white chosen by worst local body contrast (not the thin rim).
        return 1.05/(hi+.05)>=(lo+.05)/.05?Color.WHITE:Color.BLACK;
    }
    // Read the actual material below ordinary player ink. No screenshot or foreground sampling.
    // Nearest optical ancestor owns its profile, otherwise the raw scene is the background.
    static int foregroundInk(View v){
        return foregroundInk(v,0f,0f,1f,1f);
    }
    static int foregroundInk(View v,float left,float top,float right,float bottom){
        boolean light=SystemSkin.glassLight();
        if(v==null)return light?Color.BLACK:Color.WHITE;
        View root=sceneRoot(v);Texture t=root==null?null:CACHE.get(root);
        if(t==null||t.initial==null||t.initial.scene==null)return light?Color.BLACK:Color.WHITE;
        int layer=0;float overlay=0;
        for(View cur=v;cur!=null;){
            if(cur.getBackground() instanceof OpticalDrawable){
                OpticalDrawable d=(OpticalDrawable)cur.getBackground();
                if(d.panel&&!d.input){
                    layer=d.side?2:1;
                    overlay=d.side?-(.28f+.045f*d.interaction):d.baseFill+(.14f-d.baseFill)*d.interaction;
                    break;
                }
            }
            ViewParent parent=cur.getParent();cur=parent instanceof View?(View)parent:null;
        }
        v.getLocationOnScreen(INK_POS);root.getLocationOnScreen(INK_ROOT);
        float x0=INK_POS[0]-INK_ROOT[0],y0=INK_POS[1]-INK_ROOT[1];
        double lo=1,hi=0;
        // Sample the ink region rather than only the center of a long title/lyric.
        for(int i=0;i<3;i++)for(int j=0;j<3;j++){
            float x=x0+v.getWidth()*(left+(right-left)*(.14f+.36f*i));
            float y=y0+v.getHeight()*(top+(bottom-top)*(.14f+.36f*j));
            int c=opticalColorAt(t,x,y,layer,light);
            if(overlay!=0)c=blendInkColor(c,overlay<0?Color.BLACK:Color.WHITE,Math.abs(overlay));
            double lum=GlassOptics.luminance(c);lo=Math.min(lo,lum);hi=Math.max(hi,lum);
        }
        return 1.05/(hi+.05)>=(lo+.05)/.05?Color.WHITE:Color.BLACK;
    }
    private static int opticalColorAt(Texture tex,float x,float y,int layer,boolean light){
        int index=tex.firstIndex();
        Frame a=tex.complete()?tex.frames[index]:tex.initial;
        Frame b=tex.complete()?tex.frames[(index+1)%tex.frames.length]:null;
        int first=sampleOptical(a,tex,x,y,layer,light),second=b==null?first:sampleOptical(b,tex,x,y,layer,light);
        int color=blendInkColor(first,second,tex.blend());
        if(tex.transitionFrom!=null&&tex.transition<1f)
            color=blendInkColor(sampleOptical(tex.transitionFrom,tex,x,y,layer,light),color,tex.transition);
        return color;
    }
    private static int sampleOptical(Frame f,Texture t,float x,float y,int layer,boolean light){
        Bitmap b=f==null?null:layer==0?f.scene:layer==2&&f.side!=null?f.side:f.glass;
        if(b==null||b.isRecycled())return light?0xffeeeeee:0xff16233a;
        float bx=Math.max(0f,Math.min(b.getWidth()-1,x*b.getWidth()/Math.max(1f,t.width)));
        float by=Math.max(0f,Math.min(b.getHeight()-1,y*b.getHeight()/Math.max(1f,t.height)));
        int ix=(int)bx,iy=(int)by,jx=Math.min(b.getWidth()-1,ix+1),jy=Math.min(b.getHeight()-1,iy+1);
        return blendInkColor(blendInkColor(b.getPixel(ix,iy),b.getPixel(jx,iy),bx-ix),
                blendInkColor(b.getPixel(ix,jy),b.getPixel(jx,jy),bx-ix),by-iy);
    }
    private static int blendInkColor(int a,int b,float t){
        return Color.rgb(Math.round(Color.red(a)*(1-t)+Color.red(b)*t),
                Math.round(Color.green(a)*(1-t)+Color.green(b)*t),
                Math.round(Color.blue(a)*(1-t)+Color.blue(b)*t));
    }

    static Drawable sideGlassDrawable(View v,int radiusDp){
        OpticalDrawable d=new OpticalDrawable(v,true,dp(v,radiusDp),0f,true,false,false);
        d.side=true;return d;
    }

    static void input(View v) {
        if (v == null) return;
        v.setBackground(inputDrawable(v));
        opticalOutline(v);
    }
    private static void opticalOutline(View v){
        // A native external shadow is clipped at intermediate LinearLayout
        // bounds on affected OEM renderers, exposing a gray rectangle.
        // The real window overlay supplies a finite rounded shadow outside the physical body.
        v.setElevation(0f);v.setTranslationZ(0f);
        v.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        v.setClipToOutline(true);
    }
    static Drawable inputDrawable(View v) {
        // The prescribed "transparent input" has no white wash at rest.
        return new OpticalDrawable(v,true,dp(v,14),0f,false,true,false);
    }

    static void dialog(Window window) {
        if (window == null) return;
        View decor = window.getDecorView();
        window.setBackgroundDrawable(floatingDrawable(decor,32,.08f));
    }
    static void rowRipple(View v) {
        if (v != null) v.setBackground(rowRippleDrawable());
    }
    static Drawable rowRippleDrawable() {
        // No normal/selected backing fill. This is only ephemeral touch feedback,
        // intended for a row within one contiguous list panel, NOT nav tabs.
        // Dark night-ink feedback cannot compound a 14% raised glass
        // wash over the 15% white-fill ceiling; Android ripple is immediate.
        RippleDrawable ripple=new RippleDrawable(ColorStateList.valueOf(SystemSkin.glassLight()?0x10060a13:0x22060a13),null,
                new ColorDrawable(Color.WHITE));
        float density=android.content.res.Resources.getSystem().getDisplayMetrics().density;
        GradientDrawable ring=new GradientDrawable();
        ring.setColor(Color.TRANSPARENT);ring.setCornerRadius(8f*density);
        ring.setStroke(Math.max(1,Math.round(2f*density)),SystemSkin.glassLight()?0xff365578:0xffb7cce6);
        StateListDrawable focus=new StateListDrawable();
        focus.addState(new int[]{android.R.attr.state_focused},ring);
        focus.addState(new int[]{},new ColorDrawable(Color.TRANSPARENT));
        LayerDrawable layers=new LayerDrawable(new Drawable[]{ripple,focus});
        layers.setPaddingMode(LayerDrawable.PADDING_MODE_STACK);
        return layers;
    }

    private static float dp(View view,float value) {
        return value * (view == null ? 1f : view.getResources().getDisplayMetrics().density);
    }
    private static float normalFill(float fill) {
        if (fill > 1f) fill /= 100f;
        return Math.max(.05f,Math.min(.12f,Float.isNaN(fill)? .08f : fill));
    }

    private static View sceneRoot(View view) {
        if (view == null) return null;
        View scope=scopedAncestor(view);if(scope!=null)return scope;
        // A dialog's decor can be a distinct window. If its context wraps an
        // Activity, sample the owner's scene in screen coordinates instead of
        // inventing an independent light spot layout for the popup.
        Context c = view.getContext();
        for (int i=0;c!=null && i<16;i++) {
            if (c instanceof Activity) {
                View decor=((Activity)c).getWindow().getDecorView();
                if (decor != null && decor.getWidth()>0 && decor.getHeight()>0
                        && decor.isAttachedToWindow()) return decor;
                break;
            }
            if (!(c instanceof ContextWrapper)) break;
            Context next=((ContextWrapper)c).getBaseContext();
            if (next==c) break;
            c=next;
        }
        return view.getRootView();
    }

    private static final class Frame {
        final Bitmap scene,glass,side;
        Frame(Bitmap scene,Bitmap glass,Bitmap side){this.scene=scene;this.glass=glass;this.side=side;}
    }
    private static final class Texture {
        final int width,height,w,h,radius,sideRadius;
        final float density;
        final boolean light,player;
        final GlassOptics.Palette palette;
        final GlassOptics.AlbumField album;
        final boolean lyricReading;
        final Frame[] frames;
        Frame transitionFrom;
        float transition=1f;
        final Frame initial;
        volatile int built;
        volatile boolean buildAllowed,frozenFallback;
        final AtomicBoolean building=new AtomicBoolean(false);
        float phase;
        // UI thread cache shared by the five controls and both layouts.
        boolean transportInkReady,transportComplete;
        float transportPhase,transportTransition;
        int transportInk;
        Texture(int width,int height,float density,int w,int h,int radius,int sideRadius,int count,Frame first,boolean light,boolean player,GlassOptics.Palette palette,GlassOptics.AlbumField album,boolean lyricReading,float initialPhase){
            this.width=width;this.height=height;this.density=density;this.w=w;this.h=h;this.radius=radius;this.sideRadius=sideRadius;this.light=light;this.player=player;this.palette=palette;this.album=album;this.lyricReading=lyricReading;
            frames=new Frame[count];initial=first;phase=initialPhase;
            if(count==1){frames[0]=first;built=1;}
            else if(initialPhase<.0001f){frames[0]=first;built=1;}
            else built=0;
        }
        boolean complete(){return built==frames.length && frames[0]!=null && frames[0].scene!=null;}
        int firstIndex(){return complete()?(int)(phase*frames.length)%frames.length:0;}
        float blend(){float f=phase*frames.length;return complete()?f-(int)f:0f;}
    }
    private static Frame createFrame(int w,int h,int radius,int sideRadius,float phase,boolean light,boolean player,
                                     GlassOptics.Palette palette,GlassOptics.AlbumField album,boolean lyricReading){
        int[] pixels=album!=null?GlassOptics.generatePlayerReferenceScene(w,h,phase,album,lyricReading)
                :GlassOptics.generateScene(w,h,phase,light,palette);
        Bitmap original=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
        int[] side=player?pixels.clone():null;
        int[] temp=new int[pixels.length];
        for(int pass=0;pass<3;pass++){
            GlassOptics.blurHorizontal(pixels,temp,w,h,radius);
            GlassOptics.blurVertical(temp,pixels,w,h,radius);
        }
        for(int i=0;i<pixels.length;i++)pixels[i]=GlassOptics.opticalFilter(pixels[i],player&&album!=null,false,light);
        Bitmap blurred=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
        Bitmap sideBitmap=null;
        if(side!=null){
            for(int pass=0;pass<3;pass++){
                GlassOptics.blurHorizontal(side,temp,w,h,sideRadius);
                GlassOptics.blurVertical(temp,side,w,h,sideRadius);
            }
            for(int i=0;i<side.length;i++)side[i]=GlassOptics.opticalFilter(side[i],album!=null,true,light);
            sideBitmap=Bitmap.createBitmap(side,w,h,Bitmap.Config.ARGB_8888);
        }
        return new Frame(original,blurred,sideBitmap);
    }
    private static Bitmap mixBitmap(Bitmap a,Bitmap b,float t){
        if(a==null||b==null)return b==null?a:b;
        if(t<=0f)return a;if(t>=1f)return b;if(a==b)return a;
        int w=a.getWidth(),h=a.getHeight();int[] x=new int[w*h],y=new int[w*h];
        a.getPixels(x,0,w,0,0,w,h);b.getPixels(y,0,w,0,0,w,h);
        int blend=Math.round(255*t),inv=255-blend;
        for(int i=0;i<x.length;i++){
            int p=x[i],q=y[i];
            x[i]=Color.rgb((Color.red(p)*inv+Color.red(q)*blend+127)/255,
                    (Color.green(p)*inv+Color.green(q)*blend+127)/255,
                    (Color.blue(p)*inv+Color.blue(q)*blend+127)/255);
        }
        return Bitmap.createBitmap(x,w,h,Bitmap.Config.ARGB_8888);
    }
    private static Frame mixFrame(Frame a,Frame b,float t){
        if(a==null)return b;if(b==null)return a;if(t<=0f)return a;if(t>=1f)return b;
        return new Frame(mixBitmap(a.scene,b.scene,t),mixBitmap(a.glass,b.glass,t),mixBitmap(a.side,b.side,t));
    }
    private static Frame snapshot(Texture tex){
        Frame current;
        if(tex.complete()){
            int index=tex.firstIndex();
            current=mixFrame(tex.frames[index],tex.frames[(index+1)%tex.frames.length],tex.blend());
        }else current=tex.initial;
        if(tex.transitionFrom!=null&&tex.transition<1f)
            current=mixFrame(tex.transitionFrom,current,tex.transition);
        return current;
    }
    private static void startPreparation(Texture tex,View root){
        if(tex.frames.length<2 || tex.complete())return;
        tex.buildAllowed=true;
        if(!tex.building.compareAndSet(false,true))return;
        WeakReference<View> ref=new WeakReference<>(root);
        FRAME_WORKER.execute(()->{
            try{
                while(tex.buildAllowed && tex.built<tex.frames.length){
                    int i=tex.built;
                    Frame f=createFrame(tex.w,tex.h,tex.radius,tex.sideRadius,i/(float)tex.frames.length,tex.light,tex.player,tex.palette,tex.album,tex.lyricReading);
                    tex.frames[i]=f;
                    tex.built=i+1; // volatile publish of the immutable pair
                }
            }catch(OutOfMemoryError exhausted){
                // Keep frame zero static, never retry allocation on every tick.
                tex.buildAllowed=false;tex.frozenFallback=true;
                for(int i=0;i<tex.frames.length;i++)tex.frames[i]=tex.initial;
                tex.built=tex.frames.length;
            }finally{
                tex.building.set(false);
                View r=ref.get();
                if(r!=null)r.post(()->{SceneMonitor m=MONITORS.get(r);if(m!=null)m.updateTicker();});
            }
        });
    }
    private static Texture texture(View root) {
        if(root==null||root.getWidth()<1||root.getHeight()<1)return null;
        int width=root.getWidth(),height=root.getHeight();
        float density=root.getResources().getDisplayMetrics().density;
        final boolean light=SystemSkin.glassLight();
        final boolean player=PLAYER_WINDOWS.containsKey(root);
        final GlassOptics.Palette palette=PLAYER_PALETTES.get(root);
        final GlassOptics.AlbumField album=PLAYER_FIELDS.get(root);
        final boolean lyricReading=album!=null&&Boolean.TRUE.equals(PLAYER_LYRIC_READING.get(root));
        Texture old=CACHE.get(root);
        if(old!=null && old.width==width && old.height==height && old.density==density && old.light==light && old.player==player && java.util.Objects.equals(old.palette,palette)&&java.util.Objects.equals(old.album,album)
                &&old.lyricReading==lyricReading){old.phase=phaseFor(root);return old;}
        if(old!=null)old.buildAllowed=false;
        if(CACHE.size()>=MAX_CACHED_WINDOWS && !CACHE.containsKey(root)){
            Iterator<View> iterator=CACHE.keySet().iterator();
            if(iterator.hasNext()){
                View key=iterator.next();Texture dropped=CACHE.get(key);
                if(dropped!=null)dropped.buildAllowed=false;
                iterator.remove();
            }
        }
        try{
            ActivityManager am=(ActivityManager)root.getContext().getSystemService(Context.ACTIVITY_SERVICE);
            boolean low=am!=null&&am.isLowRamDevice();
            int max=low?192:MAX_TEXTURE_EDGE;
            float scale=Math.min(1f,max/(float)Math.max(width,height));
            int w=Math.max(1,Math.round(width*scale)),h=Math.max(1,Math.round(height*scale));
            float sig=BLUR_DP*density*scale;
            int radius=Math.max(1,Math.round((float)(Math.sqrt(1d+4d*sig*sig)-1d)*.5f));
            float sideSig=24f*density*scale;
            int sideRadius=Math.max(1,Math.round((float)(Math.sqrt(1d+4d*sideSig*sideSig)-1d)*.5f));
            Texture next=new Texture(width,height,density,w,h,radius,sideRadius,
                    album!=null?(low?PLAYER_LOW_RAM_FRAME_COUNT:PLAYER_FRAME_COUNT):(low?LOW_RAM_FRAME_COUNT:FRAME_COUNT),
                    createFrame(w,h,radius,sideRadius,phaseFor(root),light,player,palette,album,lyricReading),light,player,palette,album,lyricReading,phaseFor(root));
            if(old!=null&&old.w==w&&old.h==h&&old.light==light
                    && (!java.util.Objects.equals(old.palette,palette)||!java.util.Objects.equals(old.album,album)||old.lyricReading!=lyricReading)
                    &&PLAYER_WINDOWS.containsKey(root)
                    && ValueAnimator.areAnimatorsEnabled()&&!"off".equals(Prefs.get("motion","on"))
                    && root.isShown()&&root.getWindowVisibility()==View.VISIBLE){
                try{next.transitionFrom=snapshot(old);if(next.transitionFrom!=null)next.transition=0f;}
                catch(RuntimeException|OutOfMemoryError ignored){}
            }
            CACHE.put(root,next);
            return next;
        }catch(OutOfMemoryError memory){
            for(Texture t:CACHE.values())if(t!=null)t.buildAllowed=false;
            CACHE.clear();
            Texture fallback=new Texture(width,height,density,1,1,1,1,1,new Frame(null,null,null),light,player,palette,album,lyricReading,phaseFor(root));
            fallback.frozenFallback=true;
            CACHE.put(root,fallback);
            return fallback;
        }
    }
    private static Bitmap grain(){
        if(grainBitmap!=null||grainUnavailable)return grainBitmap;
        int[] pixels=new int[GRAIN_EDGE*GRAIN_EDGE];
        int seed=0x13579bdf;
        for(int i=0;i<pixels.length;i++){
            seed^=seed<<13;seed^=seed>>>17;seed^=seed<<5;
            // Low-amplitude stationary film grain, fine physical pixels.
            // It is attenuated by optical blur, so only the source scene is
            // drawn with this high-frequency overlay, not words/glass.
            int n=(seed>>>25)&127;
            int a=n<64?(n%3):((n%4));
            pixels[i]=(a<<24)|(n<64?0xffffff:0x000000);
        }
        try{grainBitmap=Bitmap.createBitmap(pixels,GRAIN_EDGE,GRAIN_EDGE,Bitmap.Config.ARGB_8888);}
        catch(OutOfMemoryError ignored){grainUnavailable=true;}
        return grainBitmap;
    }

    private static final class OpticalDrawable extends Drawable {
        private final WeakReference<View> target;
        private final boolean panel,elevated,input,lens;
        private boolean floating,side;
        private KyantBackdrop.Highlight highlightShader;
        private boolean edgeFailed;
        private java.util.function.Consumer<Integer> sideInkListener;
        private int lastSideInk;
        private LiquidEffect[] liquid;
        private boolean liquidFailed;
        private Shader lastMaterialInput;
        private OutsideShadow outsideShadow;
        private final float radius,baseFill;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final RectF rect=new RectF(), inset=new RectF(), outer=new RectF(), shadowRect=new RectF();
        private float bodyRadius;
        private final Matrix transform=new Matrix();
        private final int[] position=new int[2],origin=new int[2];
        private Bitmap cachedBitmap,cachedSecond,cachedPrevious;
        private BitmapShader shader,secondShader,previousShader,grainShader;
        private float interaction,interactionTarget;
        private boolean lensPressed,lensFocused;
        private ValueAnimator animator;
        private int alpha=255;
        OpticalDrawable(View view,boolean panel,float radius,float baseFill,boolean elevated,boolean input,boolean lens) {
            target=new WeakReference<>(view);this.panel=panel;this.radius=radius;
            this.baseFill=baseFill;this.elevated=elevated;this.input=input;this.lens=lens;
        }
        @Override public boolean isStateful() { return panel; }
        @Override protected boolean onStateChange(int[] state) {
            if(!panel) return false;
            boolean enabled=false,focus=false,pressed=false,keyboardFocus=false;
            for(int s:state) {
                if(s==android.R.attr.state_enabled) enabled=true;
                if(s==android.R.attr.state_pressed) pressed=true;
                if(s==android.R.attr.state_focused)keyboardFocus=true;
                if(s==android.R.attr.state_pressed || s==android.R.attr.state_focused
                        || s==android.R.attr.state_hovered) focus=true;
            }
            View v=target.get();
            if((lens||floating||side)&&(lensPressed!=pressed || lensFocused!=(enabled&&keyboardFocus))){
                lensPressed=pressed;lensFocused=enabled&&keyboardFocus;invalidateSelf();
            }
            // Whole list panel is material, not a giant button; rows own touch feedback.
            boolean interactive=input || (v!=null && v.isClickable()
                    && !(v instanceof android.widget.AbsListView));
            float next=interactive&&enabled&&focus?1f:0f;
            if(next==interactionTarget && (animator!=null || interaction==next))return false;
            interactionTarget=next;
            boolean motion=v!=null && v.isShown() && ValueAnimator.areAnimatorsEnabled()
                    && !"off".equals(Prefs.get("motion","on"));
            if(animator!=null){animator.cancel();animator=null;}
            if(!motion || Math.abs(interaction-next)<.001f) {interaction=next;invalidateSelf();return true;}
            if(pressed&&next>interaction) {interaction=Math.max(interaction,.2f);invalidateSelf();}
            animator=ValueAnimator.ofFloat(interaction,next);
            animator.setDuration(500L);
            animator.setInterpolator(new PathInterpolator(.16f,1f,.3f,1f));
            animator.addUpdateListener(a->{interaction=(float)a.getAnimatedValue();if(a.getAnimatedFraction()>=1f)animator=null;invalidateSelf();});
            animator.start();
            return true;
        }
        @Override public void draw(Canvas canvas) {
            View v=target.get();
            Rect b=getBounds();
            if (b.isEmpty()) return;
            outer.set(b);rect.set(b);
            float density=v==null?1f:v.getResources().getDisplayMetrics().density;
            float outerRadius=GlassOptics.roundedRadius(rect.width(),rect.height(),radius);
            bodyRadius=outerRadius;
            View root=sceneRoot(v);
            Texture tex=texture(root);
            boolean light=tex!=null?tex.light:SystemSkin.glassLight();
            int frameIndex=tex==null?0:tex.firstIndex();
            Frame first=tex==null?null:tex.complete()?tex.frames[frameIndex]:tex.initial;
            float blend=tex==null?0f:tex.blend();
            Frame second=tex!=null&&blend>0f?tex.frames[(frameIndex+1)%tex.frames.length]:null;
            Bitmap bitmap=materialBitmap(first);
            Bitmap next=materialBitmap(second);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            if(panel&&elevated&&!input&&v!=null){
                if(outsideShadow==null)outsideShadow=new OutsideShadow(v,this);
                outsideShadow.sync(v,bodyRadius,density,lens||side,light,interaction,alpha);
            }
            paint.setAlpha(alpha);
            if(v!=null&&root!=null){
                v.getLocationOnScreen(position);root.getLocationOnScreen(origin);
                monitor(root,v,position[0]-origin[0],position[1]-origin[1]);
            }
            if(input){
                // Input is intentionally transparent; underlying page remains visible.
            }else if(bitmap!=null&&v!=null){
                if(bitmap!=cachedBitmap){
                    cachedBitmap=bitmap;
                    shader=new BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
                }
                transform.setScale(tex.width/(float)bitmap.getWidth(),tex.height/(float)bitmap.getHeight());
                transform.postTranslate(origin[0]-position[0],origin[1]-position[1]);
                if(lens){
                    // Affine optical approximation: local center enlargement
                    // and a small directional displacement. Same phase/blur
                    // pair; no content readback or extra image filter.
                    float zoom=lensPressed?1.045f:1.085f;
                    transform.postScale(zoom,zoom,rect.centerX(),rect.centerY());
                    transform.postTranslate(dp(v,.9f),-dp(v,lensPressed?.5f:1.25f));
                }
                Frame previous=tex.transitionFrom;
                Bitmap prev=materialBitmap(previous);
                float reveal=prev==null?1f:tex.transition;
                if(prev!=null&&reveal<1f){
                    if(prev!=cachedPrevious){
                        cachedPrevious=prev;previousShader=new BitmapShader(prev,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
                    }
                    previousShader.setLocalMatrix(transform);
                    paint.setShader(material(previousShader,0,density,light));paint.setColor(Color.WHITE);paint.setAlpha(alpha);
                    drawSurface(canvas);
                }
                // With old snapshot underneath, derive exact over weights:
                // previous 1-reveal, first reveal*(1-blend), second reveal*blend.
                float secondWeight=next!=null&&next!=bitmap?reveal*blend:0f;
                float firstOver=(reveal-secondWeight)/Math.max(.00001f,1f-secondWeight);
                shader.setLocalMatrix(transform);
                paint.setShader(material(shader,1,density,light));paint.setColor(Color.WHITE);paint.setAlpha(Math.round(alpha*firstOver));
                drawSurface(canvas);
                // Both source and glass use matching endpoints and fraction,
                // from one actual paired frame cache, across all child Views.
                if(next!=null&&next!=bitmap&&blend>0f){
                    if(next!=cachedSecond){
                        cachedSecond=next;
                        secondShader=new BitmapShader(next,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
                    }
                    secondShader.setLocalMatrix(transform);
                    paint.setShader(material(secondShader,2,density,light));paint.setAlpha(Math.round(alpha*secondWeight));
                    drawSurface(canvas);
                }
                if(!panel){
                    Bitmap noise=grain();
                    if(noise!=null){
                        if(grainShader==null)grainShader=new BitmapShader(noise,Shader.TileMode.REPEAT,Shader.TileMode.REPEAT);
                        transform.reset();
                        transform.postTranslate(origin[0]-position[0],origin[1]-position[1]);
                        grainShader.setLocalMatrix(transform);
                        paint.setShader(grainShader);paint.setAlpha(alpha);drawSurface(canvas);
                    }
                }
            }else{
                // Low memory/unmeasured-window fallback is deterministic and
                // static, not claimed to be the CPU optical animation.
                GlassOptics.Palette safePalette=tex!=null?tex.palette:PLAYER_PALETTES.get(playerKey(v));
                paint.setShader(new LinearGradient(rect.left,rect.top,rect.right,rect.bottom,
                        new int[]{GlassOptics.fallbackColor(safePalette,light,panel,0),
                                GlassOptics.fallbackColor(safePalette,light,panel,1),
                                GlassOptics.fallbackColor(safePalette,light,panel,2)},
                        new float[]{0f,.48f,1f},Shader.TileMode.CLAMP));
                paint.setAlpha(alpha);drawSurface(canvas);
            }
            paint.setShader(null);
            if(!panel)return;
            if(side){drawSideMaterial(canvas,density,light);notifySideInk(v,tex,density,light);return;}
            // Attachment: one neutral material with a directional inner
            // upper sheen and lower dark edge. Body is never more than 14%.
            float line=Math.max(1f,density);
            float raised=.14f;
            float wash=input?0f:baseFill+(raised-baseFill)*interaction;
            paint.setColor(Color.WHITE);paint.setAlpha(Math.round(alpha*Math.min(.14f,wash)));
            if(!input)canvas.drawRoundRect(rect,bodyRadius,bodyRadius,paint);
            // Actual upstream clipped highlight stroke, only once. The old
            // full outline + second inside halo + dark stroke made bright
            // cards embossed/double-rimmed. Use role strengths with the same
            // Kyant normal/Falloff kernel and actual Plus blend.
            if(!input){
                float strength=floating?(light?.20f:.175f):(lens?(light?.18f:.225f):(light?.10f:.175f));
                drawKyantHighlight(canvas,rect,bodyRadius,density,.7f,
                        Math.min(.30f,strength+.055f*interaction),false);
            }else{
                // Transparent input uses one physical edge, no optical outer
                // shadow; its focus outline replaces (not stacks on) rest.
                if(interaction>.001f){
                    inset.set(rect);inset.inset(line*.5f,line*.5f);
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(line);
                    paint.setColor(light?0xff53647d:Color.WHITE);
                    paint.setAlpha(Math.round(alpha*(.15f+.25f*interaction)));
                    canvas.drawRoundRect(inset,Math.max(0,bodyRadius-line*.5f),Math.max(0,bodyRadius-line*.5f),paint);
                }else{
                    drawKyantHighlight(canvas,rect,bodyRadius,density,.7f,light?.11f:.15f,false);
                }
            }
            // Keep keyboard / rotary focus unambiguous on actual optical
            // buttons. It is not a normal fill or a touch-state thick border.
            if((lens||floating)&&lensFocused){
                inset.set(rect);inset.inset(2f*line,2f*line);
                paint.setShader(null);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2f*line);
                paint.setColor(light?0xff40516a:0xffcedff3);paint.setAlpha(alpha);
                canvas.drawRoundRect(inset,Math.max(0,bodyRadius-2f*line),Math.max(0,bodyRadius-2f*line),paint);
            }
            paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);
        }
        private Bitmap materialBitmap(Frame f){
            if(f==null)return null;
            return panel?(side&&f.side!=null?f.side:f.glass):f.scene;
        }
        private void drawSideMaterial(Canvas canvas,float density,boolean light){
            paint.setStyle(Paint.Style.FILL);paint.setShader(null);
            paint.setColor(Color.BLACK);paint.setAlpha(Math.round(alpha*(.28f+.045f*interaction)));
            canvas.drawRoundRect(rect,bodyRadius,bodyRadius,paint);
            drawKyantHighlight(canvas,rect,bodyRadius,density,.7f,light?.18f:.225f,true);
            if(lensFocused){
                inset.set(rect);inset.inset(2f*density,2f*density);paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2f*density);paint.setColor(light?0xff10151d:0xffe4eef8);paint.setAlpha(alpha);
                canvas.drawRoundRect(inset,Math.max(0,bodyRadius-2f*density),Math.max(0,bodyRadius-2f*density),paint);
            }
            paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);
        }
        private void drawKyantHighlight(Canvas canvas,RectF shape,float radius,float density,float widthDp,float strength,boolean sidePass){
            if(shape.width()<2||shape.height()<2||strength<=0)return;
            Shader shader=null;
            java.util.concurrent.atomic.AtomicBoolean drawn=sidePass?LOG_SIDE_DRAW:LOG_EDGE_DRAW;
            java.util.concurrent.atomic.AtomicBoolean fallback=sidePass?LOG_SIDE_FALLBACK:LOG_EDGE_FALLBACK;
            if(Build.VERSION.SDK_INT>=33&&canvas.isHardwareAccelerated()&&!edgeFailed){
                try{
                    if(highlightShader==null)highlightShader=new KyantBackdrop.Highlight();
                    shader=highlightShader.configure(shape.width(),shape.height(),radius,45f,1f);
                    KyantBackdrop.drawHighlight(canvas,shape,radius,shader,widthDp*density,
                            widthDp*.5f*density,strength*alpha/255f);
                    if(drawn.compareAndSet(false,true))
                        android.util.Log.i("YinGlass","Kyant Backdrop 1.0.0 "+(sidePass?"side":"panel")+" original highlight Canvas draw requested");
                    return;
                }catch(RuntimeException|LinkageError|OutOfMemoryError failure){
                    edgeFailed=true;highlightShader=null;
                    if(fallback.compareAndSet(false,true))
                        android.util.Log.i("YinGlass","Kyant highlight plain fallback API="+Build.VERSION.SDK_INT+" reason="+failure.getClass().getSimpleName());
                }
            }
            // Upstream HighlightStyle.Default's pre-33 behavior is no shader,
            // the exact same clipped stroke with white color and alpha/Plus.
            KyantBackdrop.drawHighlight(canvas,shape,radius,null,widthDp*density,
                    widthDp*.5f*density,strength*alpha/255f);
            if(fallback.compareAndSet(false,true))
                android.util.Log.i("YinGlass","Kyant highlight plain fallback API="+Build.VERSION.SDK_INT);
        }
        private void notifySideInk(View v,Texture tex,float density,boolean light){
            if(v==null||sideInkListener==null)return;
            int ink=sideInk(v);
            if(ink==lastSideInk)return;
            lastSideInk=ink;
            v.post(()->{if(sideInkListener!=null&&v.getBackground()==this&&lastSideInk==ink)sideInkListener.accept(ink);});
        }
        private Shader material(Shader source,int pass,float density,boolean light){
            lastMaterialInput=source;
            if(!panel||input||side||!lens||liquidFailed)return source;
            if(Build.VERSION.SDK_INT<33){shaderFallback("API_below_33");return source;}
            try{
                if(liquid==null)liquid=new LiquidEffect[3];
                if(liquid[pass]==null)liquid[pass]=new LiquidEffect();
                return liquid[pass].configure(source,rect,bodyRadius,density,lens,lensPressed,light);
            }catch(RuntimeException|LinkageError|OutOfMemoryError unsupported){
                shaderFallback(unsupported.getClass().getSimpleName());
                liquidFailed=true;liquid=null;return source;
            }
        }
        private void drawSurface(Canvas canvas){
            boolean runtime=Build.VERSION.SDK_INT>=33&&LiquidEffect.owns(paint.getShader());
            try{
                if(panel)canvas.drawRoundRect(rect,bodyRadius,bodyRadius,paint);else canvas.drawRect(rect,paint);
                if(runtime&&LOG_SHADER_DRAW.compareAndSet(false,true))
                    android.util.Log.i("YinGlass","RuntimeShader configured; Canvas draw requested API="+Build.VERSION.SDK_INT);
            }catch(RuntimeException|LinkageError|OutOfMemoryError unsupported){
                if(!runtime||lastMaterialInput==null)throw unsupported;
                shaderFallback(unsupported.getClass().getSimpleName());
                liquidFailed=true;liquid=null;paint.setShader(lastMaterialInput);
                canvas.drawRoundRect(rect,bodyRadius,bodyRadius,paint);
            }
        }
        @Override public void getOutline(Outline outline) {
            Rect b=getBounds();
            if (b.isEmpty()) { outline.setEmpty();return; }
            outline.setRoundRect(b,GlassOptics.roundedRadius(b.width(),b.height(),radius));
            // Native outer shadow disabled even if a caller later sets Z.
            // Shape remains available for clipToOutline.
            outline.setAlpha(0f);
        }
        @Override public void setAlpha(int value){alpha=Math.max(0,Math.min(255,value));invalidateSelf();}
        @Override public void setColorFilter(ColorFilter value){paint.setColorFilter(value);invalidateSelf();}
        @Override public int getOpacity(){return panel?PixelFormat.TRANSLUCENT:PixelFormat.OPAQUE;}
    }
    /**
     * True Kyant blurred outline shadow, drawn into the target scope's overlay.
     * Unlike elevation, the upstream offscreen rounded mask has a CLEAR hole and
     * finite alpha falloff. No pixels inside the panel (including child text)
     * and no rectangle. Avoid drawing partially clipped scrolling children.
     */
    private static final class OutsideShadow extends Drawable implements View.OnAttachStateChangeListener,ViewTreeObserver.OnPreDrawListener{
        private WeakReference<View> host=new WeakReference<>(null);
        private final WeakReference<View> targetRef;
        private final WeakReference<Drawable> owner;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final int[] targetPos=new int[2],rootPos=new int[2],decorPos=new int[2];
        private final Rect visible=new Rect(),targetRect=new Rect(),viewport=new Rect(),maskBounds=new Rect(),temp=new Rect();
        private final java.util.ArrayList<Rect> blockers=new java.util.ArrayList<>();
        private ViewTreeObserver observer;
        private float radius,density,state;
        private boolean lens,light;
        private int opacity;
        private long maskKey=Long.MIN_VALUE;
        private Bitmap mask;
        OutsideShadow(View target,Drawable parent){targetRef=new WeakReference<>(target);owner=new WeakReference<>(parent);target.addOnAttachStateChangeListener(this);}
        private static long hash(long h,int v){return h*1099511628211L^v;}
        private long relative(long h,Rect r){h=hash(h,r.left-targetRect.left);h=hash(h,r.top-targetRect.top);h=hash(h,r.right-targetRect.left);return hash(h,r.bottom-targetRect.top);}
        private boolean globalRect(View v,Rect out){
            if(!v.getGlobalVisibleRect(out))return false;
            out.offset(decorPos[0]-rootPos[0],decorPos[1]-rootPos[1]);return true;
        }
        void sync(View target,float rad,float den,boolean isLens,boolean daylight,float interaction,int alpha){
            radius=rad;density=den;lens=isLens;light=daylight;state=interaction;opacity=alpha;
            View scope=scopedAncestor(target);
            View root=scope!=null?scope:target.getRootView();
            ScopedPlayer scoped=SCOPED_PLAYERS.get(root);
            if(root==target||!target.isAttachedToWindow()||!target.isShown()||!target.getGlobalVisibleRect(visible)
                    ||(scoped!=null&&!scoped.active)||target.getAlpha()<=.01f){remove();return;}
            View was=host.get();
            if(was!=root){
                remove();host=new WeakReference<>(root);root.getOverlay().add(this);
                observer=root.getViewTreeObserver();if(observer.isAlive())observer.addOnPreDrawListener(this);
            }
            target.getLocationOnScreen(targetPos);root.getLocationOnScreen(rootPos);
            target.getRootView().getLocationOnScreen(decorPos);
            if(!globalRect(target,visible)){remove();return;}
            int x=targetPos[0]-rootPos[0],y=targetPos[1]-rootPos[1];
            targetRect.set(x,y,x+target.getWidth(),y+target.getHeight());
            viewport.set(0,0,root.getWidth(),root.getHeight());
            float extent=(isLens?10f:14f)*den*(1f+.08f*Math.max(0f,Math.min(1f,interaction)));
            int pad=(int)Math.ceil(extent*(2f+1f/6f))+2;
            maskBounds.set(targetRect);maskBounds.inset(-pad,-pad);
            blockers.clear();
            // Collect actual sibling occupancy + scroll/window clips. These
            // rectangles are never hard-clipped on a shadow: each gets a
            // finite smooth edge mask, preventing square dark cutoff marks.
            View branch=target;
            for(ViewParent parent=branch.getParent();parent instanceof ViewGroup;parent=branch.getParent()){
                ViewGroup group=(ViewGroup)parent;
                if(group instanceof android.widget.ScrollView||group instanceof android.widget.HorizontalScrollView
                        ||group instanceof android.widget.AbsListView){
                    if(globalRect(group,temp)&&!viewport.intersect(temp)){remove();return;}
                }
                for(int i=0;i<group.getChildCount();i++){
                    View sibling=group.getChildAt(i);
                    if(sibling==branch||!sibling.isShown()||sibling.getAlpha()<=.01f||!globalRect(sibling,temp))continue;
                    if(Rect.intersects(maskBounds,temp))blockers.add(new Rect(temp));
                }
                branch=group;if(branch==root)break;
            }
            if(!maskBounds.intersect(viewport)){remove();return;}
            float possibleW=Math.min(target.getWidth(),viewport.width()),possibleH=Math.min(target.getHeight(),viewport.height());
            float shown=Math.min(1f,visible.width()*((float)visible.height())/Math.max(1f,possibleW*possibleH));
            float fade=GlassOptics.smoothUnit((shown-.65f)/.35f)*target.getAlpha()*alpha/255f;
            if(fade<=.001f){mask=null;maskKey=Long.MIN_VALUE;invalidateSelf();return;}
            // Cache relative geometry, so a panel + its siblings moving
            // together without clipping simply translates the same mask.
            long key=relative(1469598103934665603L,maskBounds);
            key=hash(key,target.getWidth());key=hash(key,target.getHeight());key=hash(key,Float.floatToIntBits(rad));
            key=hash(key,Math.round(extent*2f));key=hash(key,Math.round(fade*255f));key=hash(key,daylight?1:0);
            // Viewport boundaries well outside the cast cannot influence it.
            int feather=(int)Math.ceil(6*den);
            Rect canonical=new Rect(Math.max(viewport.left,maskBounds.left-feather),Math.max(viewport.top,maskBounds.top-feather),
                    Math.min(viewport.right,maskBounds.right+feather),Math.min(viewport.bottom,maskBounds.bottom+feather));
            key=relative(key,canonical);
            for(Rect blocker:blockers)key=relative(key,blocker);
            boolean moved=!getBounds().equals(maskBounds);
            if(mask==null||key!=maskKey){
                mask=makeMask(extent,fade);maskKey=key;
                if(mask==null){invalidateSelf();return;}
                moved=true;
            }
            if(moved){setBounds(maskBounds);invalidateSelf();}
        }
        private Bitmap makeMask(float blur,float fade){
            // Exact upstream ShadowModifier rendering, adapted to a bounded
            // software bitmap: rounded blur, translated cast, CLEAR original
            // outline. No native elevation or invented distance falloff.
            float scale=Math.min(1f/Math.max(1f,density),512f/Math.max(maskBounds.width(),maskBounds.height()));
            int w=Math.max(1,(int)Math.ceil(maskBounds.width()*scale)),h=Math.max(1,(int)Math.ceil(maskBounds.height()*scale));
            try{
                float sx=w/(float)maskBounds.width(),sy=h/(float)maskBounds.height();
                float unit=Math.min(sx,sy);
                RectF outline=new RectF((targetRect.left-maskBounds.left)*sx,(targetRect.top-maskBounds.top)*sy,
                        (targetRect.right-maskBounds.left)*sx,(targetRect.bottom-maskBounds.top)*sy);
                // Original Shadow default alpha .10; use .08 in very light
                // mobile chrome to preserve the approved thin material, not
                // the former .36 heavyweight silhouette.
                int color=(Math.round((light?.08f:.10f)*255f)<<24);
                Bitmap bitmap=KyantBackdrop.renderShadowMask(w,h,outline,radius*unit,blur*unit,
                        blur*unit/6f,color);
                int[] pixels=new int[w*h];bitmap.getPixels(pixels,0,w,0,0,w,h);
                for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                    int i=y*w+x,c=pixels[i];int sourceAlpha=c>>>24;if(sourceAlpha==0)continue;
                    float px=maskBounds.left+(x+.5f)*maskBounds.width()/w,py=maskBounds.top+(y+.5f)*maskBounds.height()/h;
                    float a=GlassOptics.viewportFeather(px,py,viewport.left,viewport.top,viewport.right,viewport.bottom,6f*density);
                    for(Rect blocker:blockers){
                        if(a<=0f)break;
                        a*=GlassOptics.siblingFeather(px,py,blocker.left,blocker.top,blocker.right,blocker.bottom,6f*density);
                    }
                    // A downsampled mask has finite edge AA. Preserve the
                    // original CLEAR knockout and do not shade its body.
                    if(GlassOptics.roundedDistance(px-targetRect.left,py-targetRect.top,targetRect.width(),targetRect.height(),radius)<=0f)a=0f;
                    int aa=Math.max(0,Math.min(255,Math.round(sourceAlpha*a*fade)));
                    pixels[i]=aa==0?0:(aa<<24)|(c&0xffffff);
                }
                bitmap.setPixels(pixels,0,w,0,0,w,h);
                return bitmap;
            }catch(RuntimeException|OutOfMemoryError unavailable){return null;}
        }
        private void remove(){
            View root=host.get();if(root!=null)root.getOverlay().remove(this);
            if(observer!=null&&observer.isAlive())observer.removeOnPreDrawListener(this);
            observer=null;host=new WeakReference<>(null);mask=null;maskKey=Long.MIN_VALUE;
        }
        @Override public boolean onPreDraw(){
            View v=targetRef.get();
            if(v==null||v.getBackground()!=owner.get()){
                remove();if(v!=null)v.removeOnAttachStateChangeListener(this);return true;
            }
            sync(v,radius,density,lens,light,state,opacity);return true;
        }
        @Override public void onViewAttachedToWindow(View v){}
        @Override public void onViewDetachedFromWindow(View v){remove();}
        @Override public void draw(Canvas c){
            View v=targetRef.get(),r=host.get();Bitmap b=mask;
            if(v==null||r==null||b==null||v.getBackground()!=owner.get()||!v.isShown()||!v.isAttachedToWindow())return;
            ScopedPlayer scoped=SCOPED_PLAYERS.get(r);if(scoped!=null&&!scoped.active)return;
            p.setAlpha(255);
            c.drawBitmap(b,null,getBounds(),p);
            if(LOG_SHADOW_DRAW.compareAndSet(false,true))
                android.util.Log.i("YinGlass","Kyant Backdrop 1.0.0 blurred outline/CLEAR shadow Canvas draw requested API="+Build.VERSION.SDK_INT);
        }
        @Override public void setAlpha(int a){opacity=a;maskKey=Long.MIN_VALUE;invalidateSelf();}
        @Override public void setColorFilter(ColorFilter c){p.setColorFilter(c);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

    /** Actual upstream shader (Lens.kt) rather than an approximate local SDF.
     * Non-lens controls never take this route. */
    @android.annotation.TargetApi(33)
    private static final class LiquidEffect{
        private final KyantBackdrop.Refraction source=new KyantBackdrop.Refraction(false);
        static boolean owns(Shader value){return value instanceof android.graphics.RuntimeShader;}
        Shader configure(Shader input,RectF rect,float radius,float density,boolean lens,boolean pressed,boolean light){
            float height=Math.min(14f*density,Math.min(rect.width(),rect.height())*.45f);
            float amount=Math.min(18f*density,Math.min(rect.width(),rect.height())*.40f);
            return source.configure(input,rect,radius,Math.max(1f,height),amount*(pressed?.65f:1f),true);
        }
    }

}

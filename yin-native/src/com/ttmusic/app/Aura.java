package com.ttmusic.app;

import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import java.util.Random;

/** Opaque, grain-textured backdrop. All shaders are prepared outside the frame loop. */
final class Aura extends Drawable {
    static final String[] NAMES={"落日雾光","深海极光","琥珀唱片","封面取色"};
    private static final int[][] PALETTES={
        {0xff100e13,0xffff4c26,0xffd7bcff,0xffb4fff4,0xffdebaff},
        {0xff061023,0xff295ee1,0xff97ffd8,0xffb49dff,0xff55bbff},
        {0xff1b1012,0xffffae46,0xffffb2a0,0xffffdc85,0xffdb4566}
    };
    private static Bitmap grain;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
    private final Shader[] spots=new Shader[4];
    private final Shader texture;
    private final boolean car,player,low,referenceHero;
    private Shader heroShade;
    private float shadeWidth;
    private boolean shadeLight;
    private boolean energetic;
    private final int radius;
    private long elapsed,start;
    private boolean running;
    private int base;
    private Bitmap sample;
    private int style=-1;
    private long changed;
    private Bitmap old;
    private Bitmap field;
    private Canvas buffer;
    private final Paint smooth=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Runnable redraw=this::invalidateSelf;

    static int choice() {
        try { return Math.max(0,Math.min(NAMES.length-1,Integer.parseInt(Prefs.get("aura","3")))); }
        catch (NumberFormatException e) { return 0; }
    }

    static void choose(Context c,Runnable done) {
        new MusicDialog(c).setTitle("艺术风格")
                .setSingleChoiceItems(NAMES,choice(),(dialog,i)->{
                    Prefs.put("aura",String.valueOf(i));
                    AlbumTheme.refresh();
                    dialog.dismiss();
                    done.run();
                }).setNegativeButton("取消",null).show();
    }

    static boolean motion() {
        return ValueAnimator.areAnimatorsEnabled() && !"off".equals(Prefs.get("motion","on"));
    }

    Aura(Context c,boolean player,int radius) {this(c,player,radius,false);}

    Aura(Context c,boolean player,int radius,boolean referenceHero) {
        this.player=player;
        this.referenceHero=referenceHero;
        this.radius=Ui.dp(c,radius);
        car=CarUi.isEnabled(c);
        ActivityManager m=c.getSystemService(ActivityManager.class);
        low=m!=null && m.isLowRamDevice();
        if (grain==null) {
            int[] pixels=new int[128*128];
            Random r=new Random(16);
            for (int i=0;i<pixels.length;i++) pixels[i]=r.nextBoolean()?0x08ffffff:0x0c000000;
            grain=Bitmap.createBitmap(pixels,128,128,Bitmap.Config.ARGB_8888);
        }
        texture=new BitmapShader(grain,Shader.TileMode.REPEAT,Shader.TileMode.REPEAT);
        palette(null);
    }

    void palette(Bitmap cover) {
        int index=referenceHero?(SystemSkin.glassLight()?5:4):choice();
        if (style==index && sample==cover) return;
        if (field!=null && motion()) {
            old=field.copy(Bitmap.Config.ARGB_8888,false);
            changed=SystemClock.uptimeMillis();
        }
        sample=cover;
        style=index;
        int[] colors=PALETTES[index%3];
        if(referenceHero) {
            // Reference-locked blue/deep violet -> rose -> orange flow. This is a color field,
            // not a replacement logo or an image copied from the user's reference.
            boolean pale=SystemSkin.glassLight();
            colors=pale?new int[]{0xffeef0f8,0xffc5d6ee,0xffd8cbea,0xffe9cad8,0xfff5dec5}:
                         new int[]{0xff0d101d,0xff354b8b,0xff665082,0xffa55e83,0xffb98266};
            if(cover!=null && !cover.isRecycled()) {
                int[] art=AlbumTheme.extract(cover);
                int tone=pale?0xfff4f5f9:0xff4a4a60;
                colors[2]=AlbumTheme.mix(colors[2],AlbumTheme.mix(art[1],tone,.70f),.12f);
                colors[3]=AlbumTheme.mix(colors[3],AlbumTheme.mix(art[2],tone,.70f),.12f);
            }
        } else if(index==3 && cover!=null && !cover.isRecycled()) {
            colors=AlbumTheme.extract(cover);
        }
        base=colors[0];
        for (int i=0;i<4;i++) {
            int color=colors[i+1];
            spots[i]=new RadialGradient(0,0,1,new int[]{color,color,
                    (color&0xffffff)|0x88000000,color&0xffffff},new float[]{0,.26f,.61f,1},Shader.TileMode.CLAMP);
        }
        invalidateSelf();
    }

    void playbackStrength(boolean active) {energetic=active;}

    void play(boolean enabled) {
        boolean next=enabled && isVisible() && !low && motion();
        if (next==running) return;
        long now=SystemClock.uptimeMillis();
        if (next) start=now;
        else elapsed+=now-start;
        running=next;
        unscheduleSelf(redraw);
        invalidateSelf();
    }

    private void glow(Canvas c,int i,float x,float y,float w,float h,float angle) {
        c.save();
        c.translate(x,y);
        c.rotate(angle);
        c.scale(w,h);
        paint.setShader(spots[i]);
        c.drawRect(-1,-1,1,1,paint);
        c.restore();
    }

    @Override public void draw(Canvas canvas) {
        Rect area=getBounds();
        float width=area.width(), height=area.height();
        if (width<=0 || height<=0) return;
        long now=SystemClock.uptimeMillis();
        if(running && (!motion() || !isVisible())) {elapsed+=now-start;running=false;unscheduleSelf(redraw);}
        if(!motion()) old=null;
        float phase=(elapsed+(running?now-start:0))/(car?8300f:3800f);
        float a=(float)Math.sin(phase),b=(float)Math.cos(phase*.83f);
        float intensity=car?.06f:.135f;
        canvas.save();
        canvas.translate(area.left,area.top);
        canvas.clipRect(0,0,width,height);
        // Bound each animated field to a small offscreen surface, even on 2K/4K dashboards.
        int iw=width>=height ? 224 : Math.max(1,Math.round(224*width/height));
        int ih=height>=width ? 224 : Math.max(1,Math.round(224*height/width));
        if(field==null || field.getWidth()!=iw || field.getHeight()!=ih) {
            field=Bitmap.createBitmap(iw,ih,Bitmap.Config.ARGB_8888);
            buffer=new Canvas(field);
        }
        buffer.drawColor(base);
        buffer.save();
        buffer.scale(iw/width,ih/height);
        float unit=Math.min(width,height);
        if(referenceHero) {
            float spread=energetic?intensity:intensity*.60f;
            glow(buffer,0,width*(.12f+a*spread),height*(.58f+b*.07f),width*.45f,height*.85f,-20+a*10);
            glow(buffer,1,width*(.36f+b*spread),height*(.31f+a*.09f),width*.36f,height*.88f,25);
            glow(buffer,2,width*(.62f-a*spread),height*(.62f+b*.08f),width*.39f,height*.81f,-15+b*13);
            glow(buffer,3,width*(.94f-b*spread),height*(.45f-a*.08f),width*.33f,height*.66f,12);
        } else {
            glow(buffer,0,width*(.44f+a*intensity),height*(.28f+b*.07f),width*.32f,height*.88f,25+a*13);
            glow(buffer,1,width*(.9f-b*intensity),height*(.04f+a*intensity),width*.4f,height*.56f,16);
            glow(buffer,3,width*.09f,height*(1.05f+b*intensity),width*.43f,height*.59f,-15);
            glow(buffer,2,width*(.36f-b*.08f),height*(.95f-a*intensity),unit*.63f,height*.46f,22);
        }
        buffer.restore();
        canvas.save();
        canvas.scale(width/iw,height/ih);
        canvas.drawBitmap(field,0,0,smooth);
        if (old!=null) {
            float remaining=1-(now-changed)/680f;
            if(remaining<=0 || old.getWidth()!=iw || old.getHeight()!=ih) old=null;
            else {
                smooth.setAlpha(Math.round(255*remaining));
                canvas.drawBitmap(old,0,0,smooth);
                smooth.setAlpha(255);
            }
        }
        canvas.restore();
        paint.setShader(texture);
        if(referenceHero)paint.setAlpha(82);
        canvas.drawRect(0,0,width,height,paint);paint.setAlpha(255);
        // Bound the brightest possible classic player artwork, so light labels and controls retain contrast.
        if (player) canvas.drawColor(car?0xb0090910:0xa8090910);
        if(referenceHero) {
            // Vibrant outer glows remain visible; central white title has a stable dark optical
            // band. Reuse one shader per width instead of allocating on each animation frame.
            boolean pale=SystemSkin.glassLight();
            canvas.drawColor(pale?0x28f4f6fa:0x40060913);
            if(heroShade==null || shadeWidth!=width || shadeLight!=pale) {
                shadeWidth=width;shadeLight=pale;
                int[] band=pale?new int[]{0x10f4f6fa,0x48f4f6fa,0x48f4f6fa,0x10f4f6fa}:new int[]{0x18060913,0x98060913,0x98060913,0x18060913};
                heroShade=new LinearGradient(0,0,width,0,band,
                        new float[]{0,.20f,.80f,1},Shader.TileMode.CLAMP);
            }
            paint.setShader(heroShade);canvas.drawRect(0,0,width,height,paint);paint.setShader(null);
        }
        canvas.restore();
        if (running || old!=null) scheduleSelf(redraw,now+(car?96:45));
    }

    @Override public boolean setVisible(boolean visible,boolean restart) {
        boolean changed=super.setVisible(visible,restart);
        if(!visible) {play(false);old=null;}
        return changed;
    }

    @Override public void getOutline(Outline outline) {
        outline.setRoundRect(getBounds(),radius);
    }
    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }

    static void star(Canvas c,float x,float y,float r,Paint p) {
        c.save();
        c.translate(x,y);
        for(int i=0;i<8;i++) {
            c.drawRect(-r*.16f,-r,r*.16f,-r*.36f,p);
            c.rotate(45);
        }
        c.restore();
    }

    static final class Meter extends View {
        private final Paint bars=new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean playing;
        private final boolean car;
        private int color;
        Meter(Context c,int color) {
            super(c);
            car=CarUi.isEnabled(c);
            this.color=color;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void tint(int ink) { color=ink; invalidate(); }
        void play(boolean on) {
            if (playing!=on) { playing=on; invalidate(); }
        }
        @Override protected void onDraw(Canvas canvas) {
            float w=getWidth(),h=getHeight();
            float y=h*.5f;
            boolean move=playing && motion();
            bars.setColor(color);
            float phase=move?SystemClock.uptimeMillis()/(car?280f:145f):0;
            int count=w>h*3?29:5;
            float dx=w/count;
            for (int i=0;i<count;i++) {
                float l=playing?.25f+.62f*Math.abs((float)(Math.sin(phase+i*1.34f)*Math.cos(phase*.5f+i*.65f))):.16f;
                float x=(i+.5f)*dx;
                canvas.drawRoundRect(x-dx*.29f,y-l*y,x+dx*.29f,y+l*y,dx,dx,bars);
            }
            if(move) postInvalidateDelayed(car?80:33);
        }
    }
}

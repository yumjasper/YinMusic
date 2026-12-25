package com.ttmusic.app;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Deterministic miniature landscapes for playlists without supplied artwork. */
final class PlaylistArt extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path[] hills=new Path[4];
    private final LinearGradient sky;
    private final int[] inks=new int[4];
    private final int x,y;

    PlaylistArt(String title) {
        java.util.Random random=new java.util.Random(title.hashCode());
        int hue=random.nextInt(360);
        x=22+random.nextInt(56);
        y=24+random.nextInt(20);
        sky=new LinearGradient(0,0,22,72,swatch(hue,.61f,.72f),swatch(hue+35,.27f,1),Shader.TileMode.CLAMP);
        for(int i=0;i<4;i++) {
            inks[i]=swatch(hue+345+5*i,.48f+i*.09f,.83f-i*.145f);
            Path path=hills[i]=new Path();
            int level=50+i*11;
            path.moveTo(0,level+random.nextInt(18)-9);
            path.cubicTo(38,level-32+random.nextInt(54),52,level+25-random.nextInt(50),100,level-12+random.nextInt(24));
            path.lineTo(100,100); path.lineTo(0,100); path.close();
        }
    }

    private int swatch(int hue,float sat,float value) {
        return Color.HSVToColor(new float[]{hue%360,sat,value});
    }

    @Override public void draw(Canvas c) {
        Rect bounds=getBounds();
        c.save();
        c.translate(bounds.left,bounds.top);
        c.scale(bounds.width()/100f,bounds.height()/100f);
        paint.setShader(sky);
        c.drawRect(0,0,100,100,paint);
        paint.setShader(null);
        paint.setColor(0xfffff3d7);
        c.drawCircle(x,y,14,paint);
        for(int i=0;i<4;i++){
            paint.setColor(inks[i]);
            c.drawPath(hills[i],paint);
        }
        c.restore();
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}

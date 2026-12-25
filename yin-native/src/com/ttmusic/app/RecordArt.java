package com.ttmusic.app;

import android.content.Context;
import android.graphics.*;
import android.view.View;


/** Procedural cover and miniature record artwork, drawn offline. */
final class RecordArt extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int variant;


    RecordArt(Context context, int kind) {
        super(context);
        variant = kind;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private void color(int c) {
        paint.setShader(null);
        paint.setColor(c);
        paint.setStyle(Paint.Style.FILL);
    }

    private void vinyl(Canvas c, float x, float y, float r, int label) {
        color(0x40041218);
        c.drawCircle(x+1,y+4,r,paint);
        color(0xff10181b);
        paint.setShader(new SweepGradient(x,y,new int[]{0xff0c151d,0xff445460,0xff10171e,
                0xff061017,0xff495962,0xff101822,0xff0c151d},null));
        c.drawCircle(x,y,r,paint);
        color(0x35cedfe3);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(.42f);
        for(int i=0;i<19;i++) c.drawCircle(x,y,r*(.43f+i*.03f),paint);
        color(label);
        c.drawCircle(x,y,r*.365f,paint);
        color(0xff101822);
        c.drawCircle(x,y,r*.058f,paint);
    }

    @Override protected void onDraw(Canvas c) {
        float w=getWidth(), h=getHeight();
        if (variant==3) {
            Aura art=new Aura(getContext(),false,0);
            art.setBounds(0,0,getWidth(),getHeight());
            art.draw(c);
            c.scale(w/100,h/100);
            color(0xffffffff);
            paint.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
            paint.setTextSize(12);
            paint.setLetterSpacing(-.035f);
            paint.setShadowLayer(6,0,1,0x60000000);
            c.drawText("Yin-Music",21,55,paint);
            Aura.star(c,76,45,4.6f,paint);
        } else {
            float scale=Math.min(h/100f,w/215f);
            c.translate(w-87*scale,h-95*scale);
            c.scale(scale,scale);
            if(variant==1) {
                c.rotate(-14,54,62);
                for(int i=0;i<4;i++){
                    color(0xff7361d6);
                    paint.setShader(new LinearGradient(0,53-12*i,0,108,AlbumTheme.mix(Ui.PRIMARY,0xffffffff,.58f),Ui.PRIMARY,Shader.TileMode.CLAMP));
                    c.drawRoundRect(5+22*i,60-i*15,21+22*i,114,7,7,paint);
                }
            } else {
                c.rotate(13,57,62);
                color(AlbumTheme.mix(Ui.PRIMARY,0xff000000,.18f));
                c.drawRoundRect(11,25,100,116,9,9,paint);
                color(AlbumTheme.mix(Ui.PRIMARY,0xffffffff,.42f));
                c.drawRoundRect(3,34,93,125,9,9,paint);
                vinyl(c,48,78,36,AlbumTheme.mix(Ui.PRIMARY,0xffffffff,.28f));
            }
        }
    }
}
